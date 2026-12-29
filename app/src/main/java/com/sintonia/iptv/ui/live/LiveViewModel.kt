package com.sintonia.iptv.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.PlayableStream
import com.sintonia.iptv.data.repository.ProfileRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.ChannelVariantGrouper
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.domain.security.ParentalLockManager
import com.sintonia.iptv.player.PlayerFactory
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.sync.gateDuringSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

object LiveSpecialCategory {
    const val FAVORITES = "__FAVORITES__"
    const val HISTORY = "__HISTORY__"
}

data class LiveUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val categoryCounts: Map<String, Int> = emptyMap(),
    val totalChannelCount: Int = 0,
    val historyCount: Int = 0,
    val lockedCategoryIds: Set<String> = emptySet(),
    val lockedChannelIds: Set<Long> = emptySet(),
    val selectedCategoryId: String? = null,
    val groupedChannels: List<GroupedChannel> = emptyList(),
    val currentPrograms: Map<String, ProgramEntity> = emptyMap(),
    val favoriteIds: Set<Long> = emptySet(),
    val previewEnabled: Boolean = true,
    val focusedGroup: GroupedChannel? = null,
    val previewStream: PlayableStream? = null,
    val hasParentalPin: Boolean = false,
    val isSessionUnlocked: Boolean = false,
    val mappingChannel: ChannelEntity? = null,
    val availableEpgIds: List<String> = emptyList(),
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class LiveViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val curationRepository: CurationRepository,
    private val profileRepository: ProfileRepository,
    private val epgRepository: EpgRepository,
    private val userStateRepository: UserStateRepository,
    private val parentalLockManager: ParentalLockManager,
    private val preferences: AppPreferences,
    private val syncCoordinator: CatalogSyncCoordinator,
    val playerFactory: PlayerFactory
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(LiveUiState())
    val uiState: StateFlow<LiveUiState> = _uiState.asStateFlow()

    // Isolated focus & preview flows so D-pad channel scrolling NEVER recomposes the channel list or sidebar!
    private val _focusedGroup = MutableStateFlow<GroupedChannel?>(null)
    val focusedGroup: StateFlow<GroupedChannel?> = _focusedGroup.asStateFlow()

    private val _previewStream = MutableStateFlow<PlayableStream?>(null)
    val previewStream: StateFlow<PlayableStream?> = _previewStream.asStateFlow()

    private var previewDebounceJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                preferences.settings,
                parentalLockManager.unlockedUntilMs.flatMapLatest { until ->
                    kotlinx.coroutines.flow.flow {
                        emit(until)
                        val remaining = until - System.currentTimeMillis()
                        if (remaining > 0) {
                            delay(remaining)
                            emit(0L)
                        }
                    }
                }
            ) { settings, unlockedUntil -> settings to (unlockedUntil > System.currentTimeMillis()) }
                .flatMapLatest { (settings, isUnlocked) ->
                    val provider = providerRepository.getActiveProvider()
                    if (provider == null) {
                        flowOf(LiveUiState(isLoading = false))
                    } else {
                        val activeProfile = profileRepository.getActiveProfile()
                        val profileId = activeProfile.id

                        val curationFlow = combine(
                            curationRepository.observeVisibleCategories(provider.id, profileId, ContentType.LIVE)
                                .gateDuringSync(syncCoordinator.isCatalogSyncing),
                            curationRepository.observeHiddenCategoryIds(provider.id, profileId, ContentType.LIVE),
                            curationRepository.observeLockedCategoryIds(provider.id, profileId, ContentType.LIVE),
                            curationRepository.observeLockedChannelIds(provider.id),
                            catalogRepository.observeChannelCountsByCategory(provider.id)
                                .gateDuringSync(syncCoordinator.isCatalogSyncing)
                        ) { cats, hidden, lockedCats, lockedChs, counts ->
                            CurationSnapshot(cats, hidden, lockedCats, lockedChs, counts)
                        }.distinctUntilChanged()

                        val contentFlow = combine(
                            selectedCategory.flatMapLatest { catId ->
                                when (catId) {
                                    null -> catalogRepository.observeChannelsLimited(provider.id, limit = 600)
                                        .gateDuringSync(syncCoordinator.isCatalogSyncing)
                                    LiveSpecialCategory.FAVORITES, LiveSpecialCategory.HISTORY -> flowOf(emptyList())
                                    else -> catalogRepository.observeChannels(provider.id, catId)
                                        .gateDuringSync(syncCoordinator.isCatalogSyncing)
                                }
                            },
                            epgRepository.observeCurrentProgramsMap(
                                providerId = provider.id,
                                nowEpochMs = System.currentTimeMillis(),
                                epgOffsetHours = settings.epgOffsetHours
                            )
                                .gateDuringSync(syncCoordinator.isEpgSyncing)
                                .debounce(250L)
                                .distinctUntilChanged(),
                            userStateRepository.observeFavorites(provider.id, profileId),
                            userStateRepository.observeHistory(provider.id, profileId)
                        ) { channels, progs, favs, history ->
                            ContentSnapshot(channels, progs, favs, history)
                        }

                        combine(curationFlow, contentFlow) { curation, content ->
                            curation to content
                        }.mapLatest { (curation, content) ->
                            val visibleCats = if (activeProfile.isKids) {
                                curation.categories.filter { it.categoryId !in curation.lockedCategoryIds }
                            } else {
                                curation.categories
                            }
                            val favIds = content.favorites
                                .filter { it.contentType == ContentType.LIVE }
                                .map { it.contentId }
                                .toSet()
                            // Previously watched channels that are NOT favorites, ordered most-recent first
                            val nonFavHistoryIds = content.history
                                .filter { it.contentType == ContentType.LIVE && it.contentId !in favIds }
                                .map { it.contentId }
                                .distinct()

                            val selCat = selectedCategory.value
                            val resolvedChannels = when (selCat) {
                                LiveSpecialCategory.FAVORITES -> {
                                    val byId = catalogRepository.getChannelsByIds(provider.id, favIds.toList())
                                        .associateBy { it.streamId }
                                    content.favorites
                                        .filter { it.contentType == ContentType.LIVE }
                                        .mapNotNull { byId[it.contentId] }
                                }
                                LiveSpecialCategory.HISTORY -> {
                                    val byId = catalogRepository.getChannelsByIds(provider.id, nonFavHistoryIds)
                                        .associateBy { it.streamId }
                                    nonFavHistoryIds.mapNotNull { byId[it] }
                                }
                                else -> content.channels
                            }

                            val filteredChannels = resolvedChannels.filter { ch ->
                                ch.categoryId !in curation.hiddenCategoryIds &&
                                    (!activeProfile.isKids || (ch.categoryId !in curation.lockedCategoryIds && ch.streamId !in curation.lockedChannelIds))
                            }
                            // Preserve exact recency order in History without reordering by variant quality/number
                            val grouped = ChannelVariantGrouper.group(
                                channels = filteredChannels,
                                enabled = settings.groupDuplicateChannels && selCat != LiveSpecialCategory.HISTORY
                            )
                            val totalCount = visibleCats.sumOf { curation.counts[it.categoryId] ?: 0 }
                            val prevFocused = _focusedGroup.value
                            val resolvedFocused = grouped.firstOrNull { it.canonicalKey == prevFocused?.canonicalKey }
                                ?: grouped.firstOrNull()
                            _focusedGroup.value = resolvedFocused

                            _uiState.value.copy(
                                categories = visibleCats,
                                categoryCounts = curation.counts,
                                totalChannelCount = totalCount,
                                historyCount = nonFavHistoryIds.size,
                                lockedCategoryIds = curation.lockedCategoryIds,
                                lockedChannelIds = curation.lockedChannelIds,
                                selectedCategoryId = selCat,
                                groupedChannels = grouped,
                                currentPrograms = content.programs,
                                favoriteIds = favIds,
                                previewEnabled = settings.livePreviewEnabled,
                                hasParentalPin = settings.parentalPinHash.isNotBlank(),
                                isSessionUnlocked = isUnlocked,
                                isLoading = false
                            )
                        }.flowOn(Dispatchers.Default)
                    }
                }.collect { state ->
                    _uiState.value = state
                    val focused = _focusedGroup.value?.primary
                    if (!state.previewEnabled || (focused != null && isChannelLocked(focused))) stopPreview()
                }
        }
    }

    fun selectCategory(categoryId: String?) {
        previewDebounceJob?.cancel()
        _previewStream.value = null
        selectedCategory.value = categoryId
    }

    fun isChannelLocked(channel: ChannelEntity): Boolean {
        val st = _uiState.value
        if (!st.hasParentalPin || parentalLockManager.isSessionUnlocked()) return false
        return channel.streamId in st.lockedChannelIds || channel.categoryId in st.lockedCategoryIds
    }

    fun isCategoryLocked(categoryId: String?): Boolean {
        if (categoryId == null || categoryId == LiveSpecialCategory.FAVORITES || categoryId == LiveSpecialCategory.HISTORY) return false
        val st = _uiState.value
        if (!st.hasParentalPin || parentalLockManager.isSessionUnlocked()) return false
        return categoryId in st.lockedCategoryIds
    }

    suspend fun verifyPin(pin: String): Boolean = parentalLockManager.verifyAndUnlock(pin)

    fun onFocusChannel(group: GroupedChannel, allowAutoPreview: Boolean) {
        val channel = group.primary
        if (_focusedGroup.value?.canonicalKey != group.canonicalKey) {
            _focusedGroup.value = group
        }

        if (!allowAutoPreview || !_uiState.value.previewEnabled || isChannelLocked(channel)) {
            stopPreview()
            return
        }
        previewDebounceJob?.cancel()
        if (_previewStream.value?.contentId == channel.streamId) return
        _previewStream.value = null

        // 700ms debounce prevents rapid ExoPlayer/MediaCodec churn on TV devices during D-pad scrolling
        previewDebounceJob = viewModelScope.launch {
            delay(700L)
            val provider = providerRepository.getActiveProvider() ?: return@launch
            if (channel.providerId != provider.id || isChannelLocked(channel)) return@launch
            val stream = catalogRepository.buildLiveStream(provider, channel)
            if (stream.url.isBlank() || isChannelLocked(channel)) return@launch
            _previewStream.value = stream
        }
    }

    fun stopPreview() {
        previewDebounceJob?.cancel()
        _previewStream.value = null
    }

    fun toggleFavorite(channelId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.toggleFavorite(provider.id, ContentType.LIVE, channelId, profileId)
        }
    }

    fun removeFromHistory(channelId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.removeHistoryItem(provider.id, ContentType.LIVE, channelId, profileId)
        }
    }

    fun openManualEpgMapper(channel: ChannelEntity) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val ids = curationRepository.getAvailableEpgChannelIds(provider.id)
            _uiState.update { it.copy(mappingChannel = channel, availableEpgIds = ids) }
        }
    }

    fun dismissManualEpgMapper() {
        _uiState.update { it.copy(mappingChannel = null) }
    }

    fun assignManualEpg(channel: ChannelEntity, epgChannelId: String) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            curationRepository.assignManualEpg(provider.id, channel.streamId, epgChannelId)
            _uiState.update { it.copy(mappingChannel = null) }
        }
    }

    private data class CurationSnapshot(
        val categories: List<CategoryEntity>,
        val hiddenCategoryIds: Set<String>,
        val lockedCategoryIds: Set<String>,
        val lockedChannelIds: Set<Long>,
        val counts: Map<String, Int>
    )

    private data class ContentSnapshot(
        val channels: List<ChannelEntity>,
        val programs: Map<String, ProgramEntity>,
        val favorites: List<com.sintonia.iptv.data.local.FavoriteEntity>,
        val history: List<com.sintonia.iptv.data.local.WatchHistoryEntity>
    )
}
