package com.sintonia.iptv.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.prefs.BufferProfile
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.PlayableStream
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SyncRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.ChannelVariant
import com.sintonia.iptv.domain.catalog.ChannelVariantGrouper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import com.sintonia.iptv.domain.security.ParentalLockManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class AspectMode(val label: String) {
    FIT("Ajustar"),
    FILL("Preencher"),
    ZOOM("Zoom")
}

object DrawerSpecialFilter {
    const val ALL = "__ALL__"
    const val FAVORITES = "__FAVORITES__"
    const val RECENTS = "__RECENTS__"
}

data class PlayerUiState(
    val stream: PlayableStream? = null,
    val isLoading: Boolean = true,
    val requiresPin: Boolean = false,
    val errorMessage: String? = null,
    val reconnectMessage: String? = null,
    val retryNonce: Int = 0,
    val bufferProfile: BufferProfile = BufferProfile.BALANCED,
    val activeStreamFormat: String = "ts",
    val liveCategories: List<CategoryEntity> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val favoriteChannelIds: Set<Long> = emptySet(),
    val recentChannelIds: List<Long> = emptyList(),
    val currentPrograms: Map<String, ProgramEntity> = emptyMap(),
    val currentChannel: ChannelEntity? = null,
    val channelVariants: List<ChannelVariant> = emptyList(),
    val previousChannelId: Long? = null,
    val nowProgram: ProgramEntity? = null,
    val nextProgram: ProgramEntity? = null,
    val nextEpisode: EpisodeEntity? = null,
    val isFavorite: Boolean = false,
    val aspectMode: AspectMode = AspectMode.FIT,
    val playbackSpeed: Float = 1f,
    val channelDigitsBuffer: String = "",
    val canTimeshift: Boolean = false,
    val isInTimeshift: Boolean = false,
    val timeshiftStartMs: Long = 0L
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val curationRepository: CurationRepository,
    private val epgRepository: EpgRepository,
    private val userStateRepository: UserStateRepository,
    private val syncRepository: SyncRepository,
    private val preferences: AppPreferences,
    private val parentalLockManager: ParentalLockManager,
    val playerFactory: PlayerFactory
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var activeProvider: ProviderEntity? = null
    private var digitJob: Job? = null
    private var loadJob: Job? = null
    private var epgJob: Job? = null
    private var pendingPlayback: (() -> Unit)? = null

    suspend fun verifyPin(pin: String) = parentalLockManager.verifyAndUnlock(pin)

    fun resumeProtectedPlayback() {
        if (!parentalLockManager.isSessionUnlocked()) return
        pendingPlayback?.invoke()
    }

    private suspend fun requiresPin(
        providerId: Long,
        profileId: Long,
        type: String,
        categoryId: String,
        channelId: Long? = null
    ): Boolean {
        if (parentalLockManager.isSessionUnlocked() || !parentalLockManager.hasPinConfigured()) return false
        val locked = categoryId in curationRepository.observeLockedCategoryIds(providerId, profileId, type).first() ||
            (channelId != null && channelId in curationRepository.observeLockedChannelIds(providerId).first())
        if (locked) _uiState.update { it.copy(isLoading = false, requiresPin = true, stream = null) }
        return locked
    }
    private var reconnectJob: Job? = null
    private var lastSavedAtMs: Long = System.currentTimeMillis()
    private var recordedSessionStart = false

    private var reconnectAttempt = 0
    private var hasTriedFormatFallback = false
    private val failedVariantIds = mutableSetOf<Long>()

    // Cached live directory so channel zapping (CH+/CH-, drawer, digits) NEVER reloads 10k channels from SQLite!
    private var cachedLiveKey: Pair<Long, Long>? = null
    private var cachedLiveChannels: List<ChannelEntity> = emptyList()
    private var cachedLiveChannelsById: Map<Long, ChannelEntity> = emptyMap()
    private var cachedLiveChannelsByCategory: Map<String, List<ChannelEntity>> = emptyMap()
    private var cachedLiveCategories: List<CategoryEntity> = emptyList()
    private var cachedFavoriteIds: Set<Long> = emptySet()
    private var cachedRecentIds: List<Long> = emptyList()
    private var cachedPrograms: Map<String, ProgramEntity> = emptyMap()
    private var cachedProgramsAtMs: Long = 0L

    fun loadTarget(
        contentType: String,
        contentId: Long,
        parentSeriesId: Long = 0L,
        catchupStartMs: Long = 0L,
        catchupDurationMin: Int = 0,
        catchupTitle: String = "",
        formatOverride: String? = null
    ) {
        reconnectJob?.cancel()
        reconnectAttempt = 0
        if (formatOverride == null) {
            hasTriedFormatFallback = false
            failedVariantIds.clear()
        }

        loadJob?.cancel()
        epgJob?.cancel()
        pendingPlayback = {
            loadTarget(contentType, contentId, parentSeriesId, catchupStartMs, catchupDurationMin, catchupTitle, formatOverride)
        }
        loadJob = viewModelScope.launch {
            val settings = preferences.settings.first()
            val profileId = settings.activeProfileId
            val activeFormat = formatOverride ?: settings.liveStreamFormat
            _uiState.update {
                it.copy(
                    isLoading = true,
                    requiresPin = false,
                    errorMessage = null,
                    reconnectMessage = null,
                    bufferProfile = settings.bufferProfile,
                    activeStreamFormat = activeFormat
                )
            }
            val provider = providerRepository.getActiveProvider()
            if (provider == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Nenhum provedor ativo.") }
                return@launch
            }
            activeProvider = provider
            recordedSessionStart = false
            lastSavedAtMs = System.currentTimeMillis()

            when (contentType) {
                ContentType.LIVE -> {
                    val liveBundle = withContext(Dispatchers.IO) {
                        val cacheKey = provider.id to profileId
                        val nowMs = System.currentTimeMillis()
                        val useCache = cachedLiveKey == cacheKey && cachedLiveChannels.isNotEmpty()

                        val visibleChannels: List<ChannelEntity>
                        val categories: List<CategoryEntity>
                        val favIds: Set<Long>
                        val recentIds: List<Long>
                        val programsMap: Map<String, ProgramEntity>

                        if (useCache) {
                            visibleChannels = cachedLiveChannels
                            categories = cachedLiveCategories
                            favIds = cachedFavoriteIds
                            recentIds = cachedRecentIds
                            programsMap = if (nowMs - cachedProgramsAtMs < 60_000L) {
                                cachedPrograms
                            } else {
                                epgRepository.observeCurrentProgramsMap(
                                    providerId = provider.id,
                                    nowEpochMs = nowMs,
                                    epgOffsetHours = settings.epgOffsetHours
                                ).first().also {
                                    cachedPrograms = it
                                    cachedProgramsAtMs = nowMs
                                }
                            }
                        } else {
                            val hiddenCats = curationRepository.observeHiddenCategoryIds(provider.id, profileId, ContentType.LIVE).first()
                            val allChannels = catalogRepository.getChannels(provider.id)
                            visibleChannels = allChannels.filter { it.categoryId !in hiddenCats }
                            categories = curationRepository.observeVisibleCategories(provider.id, profileId, ContentType.LIVE).first()
                            favIds = userStateRepository.observeFavorites(provider.id, profileId).first()
                                .filter { it.contentType == ContentType.LIVE }
                                .map { it.contentId }
                                .toSet()
                            recentIds = userStateRepository.observeHistory(provider.id, profileId).first()
                                .filter { it.contentType == ContentType.LIVE && it.contentId !in favIds }
                                .map { it.contentId }
                                .distinct()
                                .take(30)
                            programsMap = epgRepository.observeCurrentProgramsMap(
                                providerId = provider.id,
                                nowEpochMs = nowMs,
                                epgOffsetHours = settings.epgOffsetHours
                            ).first()

                            cachedLiveKey = cacheKey
                            cachedLiveChannels = visibleChannels
                            cachedLiveChannelsById = visibleChannels.associateBy { it.streamId }
                            cachedLiveChannelsByCategory = visibleChannels.groupBy { it.categoryId }
                            cachedLiveCategories = categories
                            cachedFavoriteIds = favIds
                            cachedRecentIds = recentIds
                            cachedPrograms = programsMap
                            cachedProgramsAtMs = nowMs
                        }

                        val channel = cachedLiveChannelsById[contentId]
                            ?: catalogRepository.getChannel(provider.id, contentId)
                            ?: return@withContext null

                        val sameCat = if (channel.categoryId.isNotBlank()) {
                            cachedLiveChannelsByCategory[channel.categoryId].orEmpty()
                        } else visibleChannels
                        val variants = ChannelVariantGrouper.findGroupForChannel(sameCat, channel.streamId)?.variants.orEmpty()
                        LiveLoadBundle(channel, visibleChannels, categories, favIds, recentIds, programsMap, variants)
                    }
                    if (liveBundle == null) {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "Canal não encontrado.") }
                        return@launch
                    }
                    val channel = liveBundle.channel
                    if (requiresPin(provider.id, profileId, ContentType.LIVE, channel.categoryId, channel.streamId)) return@launch
                    val channels = liveBundle.channels
                    val categories = liveBundle.categories
                    val favIds = liveBundle.favIds
                    val recentIds = liveBundle.recentIds
                    val programsMap = liveBundle.programsMap
                    val variants = liveBundle.variants
                    val prevLast = settings.lastChannelId
                    val previousId = if (prevLast != null && prevLast != channel.streamId) prevLast else _uiState.value.previousChannelId
                    preferences.setLastChannelId(channel.streamId)

                    val isCatchupMode = catchupStartMs > 0L && catchupDurationMin > 0
                    val stream = if (isCatchupMode) {
                        catalogRepository.buildCatchupStream(
                            provider = provider,
                            channel = channel,
                            programTitle = catchupTitle.ifBlank { channel.name },
                            startEpochMs = catchupStartMs,
                            durationMinutes = catchupDurationMin
                        )
                    } else {
                        catalogRepository.buildLiveStream(provider, channel, formatOverride = activeFormat)
                    }
                    val fav = channel.streamId in favIds
                    val canTimeshift = provider.type == ProviderType.XTREAM && channel.hasCatchup
                    _uiState.update {
                        it.copy(
                            stream = stream,
                            isLoading = false,
                            liveCategories = categories,
                            channels = channels,
                            favoriteChannelIds = favIds,
                            recentChannelIds = recentIds,
                            currentPrograms = programsMap,
                            currentChannel = channel,
                            nowProgram = null,
                            nextProgram = null,
                            channelVariants = variants,
                            previousChannelId = previousId,
                            isFavorite = fav,
                            nextEpisode = null,
                            canTimeshift = canTimeshift,
                            isInTimeshift = isCatchupMode,
                            timeshiftStartMs = if (isCatchupMode) catchupStartMs else 0L
                        )
                    }
                    loadChannelEpg(provider, channel)
                }

                ContentType.MOVIE -> {
                    val movie = catalogRepository.getMovie(provider.id, contentId)
                    if (movie == null) {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "Filme não encontrado.") }
                        return@launch
                    }
                    if (requiresPin(provider.id, profileId, ContentType.MOVIE, movie.categoryId)) return@launch
                    val history = userStateRepository.getHistoryItem(provider.id, ContentType.MOVIE, movie.streamId, profileId)
                    val resumeMs = computeResumeMs(history?.positionMs ?: 0L, history?.durationMs ?: 0L)
                    val stream = catalogRepository.buildMovieStream(provider, movie, resumeMs)
                    val fav = userStateRepository.observeIsFavorite(provider.id, ContentType.MOVIE, movie.streamId, profileId).first()
                    _uiState.update {
                        it.copy(
                            stream = stream,
                            isLoading = false,
                            currentChannel = null,
                            nowProgram = null,
                            nextProgram = null,
                            nextEpisode = null,
                            isFavorite = fav,
                            canTimeshift = false,
                            isInTimeshift = false,
                            timeshiftStartMs = 0L
                        )
                    }
                }

                ContentType.EPISODE -> {
                    val episode = catalogRepository.getEpisode(provider.id, contentId)
                    val seriesId = episode?.seriesId ?: parentSeriesId
                    val series = catalogRepository.observeSeriesById(provider.id, seriesId).first()
                    if (episode == null || series == null) {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "Episódio não encontrado.") }
                        return@launch
                    }
                    if (requiresPin(provider.id, profileId, ContentType.SERIES, series.categoryId)) return@launch
                    val allEpisodes = catalogRepository.getEpisodes(provider.id, seriesId)
                    val idx = allEpisodes.indexOfFirst { it.episodeId == episode.episodeId }
                    val nextEp = if (idx >= 0 && idx + 1 < allEpisodes.size) allEpisodes[idx + 1] else null

                    val history = userStateRepository.getHistoryItem(provider.id, ContentType.EPISODE, episode.episodeId, profileId)
                    val resumeMs = computeResumeMs(history?.positionMs ?: 0L, history?.durationMs ?: 0L)
                    val stream = catalogRepository.buildEpisodeStream(provider, series, episode, resumeMs)
                    val fav = userStateRepository.observeIsFavorite(provider.id, ContentType.SERIES, series.seriesId, profileId).first()
                    _uiState.update {
                        it.copy(
                            stream = stream,
                            isLoading = false,
                            currentChannel = null,
                            nowProgram = null,
                            nextProgram = null,
                            nextEpisode = nextEp,
                            isFavorite = fav,
                            canTimeshift = false,
                            isInTimeshift = false,
                            timeshiftStartMs = 0L
                        )
                    }
                }
            }
        }
    }

    private suspend fun buildAlternative(provider: ProviderEntity, channel: ChannelEntity): PlayableStream? {
        val profileId = preferences.settings.first().activeProfileId
        if (requiresPin(provider.id, profileId, ContentType.LIVE, channel.categoryId, channel.streamId)) {
            pendingPlayback = { loadTarget(ContentType.LIVE, channel.streamId) }
            return null
        }
        return catalogRepository.buildLiveStream(provider, channel)
    }

    fun onStreamUnavailable() {
        reconnectJob?.cancel()
        _uiState.update {
            it.copy(isLoading = false, reconnectMessage = null,
                errorMessage = "Não foi possível abrir o conteúdo. Verifique as credenciais e sincronize o provedor.")
        }
    }

    fun onPlaybackRecovered() {
        reconnectJob?.cancel()
        reconnectAttempt = 0
        _uiState.update { it.copy(reconnectMessage = null, errorMessage = null) }
    }

    fun onPlaybackError(rawMessage: String) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            val settings = preferences.settings.first()
            val provider = activeProvider
            val state = _uiState.value
            val isLiveXtream = provider?.type == ProviderType.XTREAM &&
                state.stream?.isLive == true &&
                state.currentChannel != null &&
                state.currentChannel.directUrl.isBlank()

            val decision = StreamResiliencePolicy.decideRecovery(
                attemptSoFar = reconnectAttempt,
                isLiveXtream = isLiveXtream,
                autoFallbackEnabled = settings.autoFallbackFormat,
                hasTriedFormatFallback = hasTriedFormatFallback,
                currentFormat = state.activeStreamFormat
            )

            when (decision.action) {
                RecoveryActionType.RETRY_SAME_STREAM -> {
                    reconnectAttempt = decision.nextAttempt
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            reconnectMessage = "Reconectando (${decision.nextAttempt}/${StreamResiliencePolicy.MAX_RETRIES})…"
                        )
                    }
                    delay(decision.delayMs)
                    _uiState.update { it.copy(retryNonce = it.retryNonce + 1) }
                }

                RecoveryActionType.SWITCH_FORMAT -> {
                    hasTriedFormatFallback = true
                    reconnectAttempt = 0
                    val nextFormat = decision.nextFormat ?: "m3u8"
                    val ch = state.currentChannel ?: return@launch
                    val prov = provider ?: return@launch
                    if (requiresPin(prov.id, settings.activeProfileId, ContentType.LIVE, ch.categoryId, ch.streamId)) return@launch
                    val label = if (nextFormat == "m3u8") "HLS (.m3u8)" else "MPEG-TS (.ts)"
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            reconnectMessage = "Alternando stream para $label…"
                        )
                    }
                    delay(decision.delayMs)
                    val fallbackStream = catalogRepository.buildLiveStream(prov, ch, formatOverride = nextFormat)
                    _uiState.update {
                        it.copy(
                            stream = fallbackStream,
                            activeStreamFormat = nextFormat,
                            retryNonce = it.retryNonce + 1
                        )
                    }
                }

                RecoveryActionType.GIVE_UP -> {
                    val curCh = state.currentChannel
                    if (curCh != null && state.channelVariants.size > 1 && provider != null) {
                        failedVariantIds += curCh.streamId
                        val nextVariant = state.channelVariants.firstOrNull { it.channel.streamId !in failedVariantIds }
                        if (nextVariant != null) {
                            reconnectAttempt = 0
                            hasTriedFormatFallback = false
                            _uiState.update {
                                it.copy(
                                    errorMessage = null,
                                    reconnectMessage = "Alternando para fonte ${nextVariant.qualityLabel}…"
                                )
                            }
                            delay(500L)
                            val altStream = buildAlternative(provider, nextVariant.channel) ?: return@launch
                            _uiState.update {
                                it.copy(
                                    stream = altStream,
                                    currentChannel = nextVariant.channel,
                                    retryNonce = it.retryNonce + 1
                                )
                            }
                            return@launch
                        }
                    }
                    _uiState.update {
                        it.copy(
                            reconnectMessage = null,
                            errorMessage = rawMessage.ifBlank { "Falha na reprodução do stream." }
                        )
                    }
                }
            }
        }
    }

    fun manualRetry() {
        reconnectJob?.cancel()
        reconnectAttempt = 0
        hasTriedFormatFallback = false
        failedVariantIds.clear()
        _uiState.update {
            it.copy(
                errorMessage = null,
                reconnectMessage = null,
                retryNonce = it.retryNonce + 1
            )
        }
    }

    /**
     * Called when playback fails to produce its first frame, even without format metadata.
     * Immediately switches live channels to a compatible non-4K/non-HEVC variant
     * or fails fast with a clear hardware message instead of retrying 3 times.
     */
    fun onUnsupportedVideoCodecOrResolution(
        videoWidth: Int,
        videoHeight: Int,
        mimeType: String?
    ) {
        reconnectJob?.cancel()
        reconnectAttempt = 0

        val state = _uiState.value
        val provider = activeProvider
        val curCh = state.currentChannel
        if (state.stream?.isLive == true && curCh != null && state.channelVariants.size > 1 && provider != null) {
            failedVariantIds += curCh.streamId
            val nextVariant = StreamResiliencePolicy.selectBestCompatibleVariant(
                variants = state.channelVariants,
                failedVariantIds = failedVariantIds,
                currentStreamId = curCh.streamId
            )
            if (nextVariant != null) {
                hasTriedFormatFallback = false
                reconnectJob = viewModelScope.launch {
                    val currentLabel = state.channelVariants
                        .firstOrNull { it.channel.streamId == curCh.streamId }
                        ?.qualityLabel
                        ?: curCh.name
                    _uiState.update {
                        it.copy(
                            errorMessage = null,
                            reconnectMessage = "Sem imagem em $currentLabel. Tentando ${nextVariant.qualityLabel}…"
                        )
                    }
                    delay(350L)
                    val altStream = buildAlternative(provider, nextVariant.channel) ?: return@launch
                    preferences.setLastChannelId(nextVariant.channel.streamId)
                    _uiState.update {
                        it.copy(
                            stream = altStream,
                            currentChannel = nextVariant.channel,
                            isFavorite = nextVariant.channel.streamId in it.favoriteChannelIds,
                            canTimeshift = provider.type == ProviderType.XTREAM && nextVariant.channel.hasCatchup,
                            retryNonce = it.retryNonce + 1
                        )
                    }
                    loadChannelEpg(provider, nextVariant.channel)
                }
                return
            }
        }

        val message = StreamResiliencePolicy.buildUnsupportedVideoMessage(
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            mimeType = mimeType,
            title = state.stream?.title.orEmpty()
        )
        _uiState.update {
            it.copy(
                reconnectMessage = null,
                errorMessage = message
            )
        }
    }

    fun stepBackTimeshift(rewindSeconds: Long = 30L) {
        val state = _uiState.value
        val channel = state.currentChannel ?: return
        if (!state.canTimeshift) return

        val now = System.currentTimeMillis()
        val baseReferenceMs = if (state.isInTimeshift && state.timeshiftStartMs > 0L) {
            state.timeshiftStartMs
        } else {
            now
        }
        val req = StreamResiliencePolicy.computeTimeshiftWindow(
            nowEpochMs = baseReferenceMs,
            rewindSeconds = rewindSeconds,
            programStartMs = state.nowProgram?.startEpochMs,
            programEndMs = state.nowProgram?.endEpochMs,
            programTitle = state.nowProgram?.title,
            channelName = channel.name,
            catchupDays = channel.catchupDays
        )
        loadTarget(
            contentType = ContentType.LIVE,
            contentId = channel.streamId,
            catchupStartMs = req.startEpochMs,
            catchupDurationMin = req.durationMinutes,
            catchupTitle = req.title
        )
    }

    fun restartCurrentProgram() {
        val state = _uiState.value
        val channel = state.currentChannel ?: return
        val prog = state.nowProgram ?: return
        if (!state.canTimeshift) return
        val durMin = (((prog.endEpochMs - prog.startEpochMs) / 60_000L).toInt()).coerceIn(5, 240)
        loadTarget(
            contentType = ContentType.LIVE,
            contentId = channel.streamId,
            catchupStartMs = prog.startEpochMs,
            catchupDurationMin = durMin,
            catchupTitle = prog.title
        )
    }

    fun returnToLive() {
        val ch = _uiState.value.currentChannel ?: return
        loadTarget(ContentType.LIVE, ch.streamId)
    }

    private fun loadChannelEpg(provider: ProviderEntity, channel: ChannelEntity) {
        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            val offset = preferences.settings.first().epgOffsetHours
            var upcoming = epgRepository.getUpcomingForChannel(
                providerId = provider.id,
                epgId = channel.epgChannelId,
                epgOffsetHours = offset,
                limit = 4
            )
            if (upcoming.isEmpty()) {
                upcoming = syncRepository.fetchShortEpgFallback(provider, channel)
            }
            val now = System.currentTimeMillis()
            val current = upcoming.firstOrNull { it.startEpochMs <= now && it.endEpochMs > now }
            val next = upcoming.firstOrNull { it.startEpochMs > now }
            _uiState.update {
                if (it.currentChannel?.streamId == channel.streamId) it.copy(nowProgram = current, nextProgram = next)
                else it
            }
        }
    }

    fun zapChannel(delta: Int) {
        val state = _uiState.value
        val channels = state.channels
        val current = state.currentChannel ?: return
        if (channels.size <= 1) return
        val idx = channels.indexOfFirst { it.streamId == current.streamId }
        if (idx < 0) return
        val nextIdx = (idx + delta + channels.size) % channels.size
        selectChannel(channels[nextIdx])
    }

    fun switchToLastChannel() {
        val prevId = _uiState.value.previousChannelId ?: return
        val target = _uiState.value.channels.firstOrNull { it.streamId == prevId } ?: return
        selectChannel(target)
    }

    fun selectChannel(channel: ChannelEntity) {
        val current = _uiState.value.currentChannel
        if (current?.streamId == channel.streamId && !_uiState.value.isInTimeshift) return
        _uiState.update { it.copy(previousChannelId = current?.streamId) }
        loadTarget(ContentType.LIVE, channel.streamId)
    }

    fun onNumberDigit(digit: Int) {
        if (_uiState.value.currentChannel == null) return
        val nextBuf = (_uiState.value.channelDigitsBuffer + digit.toString()).takeLast(4)
        _uiState.update { it.copy(channelDigitsBuffer = nextBuf) }
        digitJob?.cancel()
        digitJob = viewModelScope.launch {
            delay(1_400L)
            val targetNum = nextBuf.toIntOrNull()
            _uiState.update { it.copy(channelDigitsBuffer = "") }
            if (targetNum != null) {
                val match = _uiState.value.channels.firstOrNull { it.channelNumber == targetNum }
                if (match != null) selectChannel(match)
            }
        }
    }

    fun playNextEpisode() {
        val next = _uiState.value.nextEpisode ?: return
        loadTarget(ContentType.EPISODE, next.episodeId, parentSeriesId = next.seriesId)
    }

    fun switchVariant(variant: ChannelVariant) {
        val current = _uiState.value.currentChannel
        if (current?.streamId == variant.channel.streamId) return
        loadTarget(ContentType.LIVE, variant.channel.streamId)
    }

    fun toggleFavorite() {
        val provider = activeProvider ?: return
        val stream = _uiState.value.stream ?: return
        val favType = if (stream.contentType == ContentType.EPISODE) ContentType.SERIES else stream.contentType
        val favId = if (stream.contentType == ContentType.EPISODE) stream.parentSeriesId else stream.contentId
        viewModelScope.launch {
            val profileId = preferences.settings.first().activeProfileId
            val nowFav = userStateRepository.toggleFavorite(provider.id, favType, favId, profileId)
            _uiState.update { st ->
                val updatedFavs = if (favType == ContentType.LIVE) {
                    if (nowFav) st.favoriteChannelIds + favId else st.favoriteChannelIds - favId
                } else st.favoriteChannelIds
                if (favType == ContentType.LIVE) {
                    cachedFavoriteIds = updatedFavs
                }
                st.copy(isFavorite = if (st.stream == stream) nowFav else st.isFavorite, favoriteChannelIds = updatedFavs)
            }
        }
    }

    fun cycleAspectMode() {
        val all = AspectMode.entries
        val next = all[(_uiState.value.aspectMode.ordinal + 1) % all.size]
        _uiState.update { it.copy(aspectMode = next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun saveProgress(positionMs: Long, durationMs: Long) {
        val provider = activeProvider ?: return
        val stream = _uiState.value.stream ?: return
        val now = System.currentTimeMillis()
        val delta = (now - lastSavedAtMs).coerceIn(0L, 60_000L)
        lastSavedAtMs = now
        val isNew = !recordedSessionStart
        recordedSessionStart = true

        viewModelScope.launch {
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.recordProgress(
                providerId = provider.id,
                contentType = stream.contentType,
                contentId = stream.contentId,
                parentSeriesId = stream.parentSeriesId,
                title = stream.title,
                posterUrl = stream.logoUrl,
                categoryId = stream.categoryId,
                genre = stream.genre,
                positionMs = if (stream.isLive) 0L else positionMs,
                durationMs = if (stream.isLive) 0L else durationMs,
                deltaWatchedMs = delta,
                isNewSession = isNew,
                profileId = profileId
            )
        }
    }

    private fun computeResumeMs(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L || positionMs <= 0L) return 0L
        val ratio = positionMs.toFloat() / durationMs.toFloat()
        return if (ratio in 0.03f..0.92f) positionMs else 0L
    }

    private data class LiveLoadBundle(
        val channel: ChannelEntity,
        val channels: List<ChannelEntity>,
        val categories: List<CategoryEntity>,
        val favIds: Set<Long>,
        val recentIds: List<Long>,
        val programsMap: Map<String, ProgramEntity>,
        val variants: List<ChannelVariant>
    )
}
