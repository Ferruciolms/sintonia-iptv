package com.sintonia.iptv.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpgReminderEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.ProfileRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.ChannelVariantGrouper
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.domain.security.ParentalLockManager
import com.sintonia.iptv.player.ZapPlaylist
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.sync.EpgReminderScheduler
import com.sintonia.iptv.sync.gateDuringSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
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
    val favoriteIds: Set<Long> = emptySet(),
    val hasParentalPin: Boolean = false,
    val isSessionUnlocked: Boolean = false,
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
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
    private val reminderScheduler: EpgReminderScheduler,
    private val zapPlaylist: ZapPlaylist
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(LiveUiState())
    val uiState: StateFlow<LiveUiState> = _uiState.asStateFlow()

    val guides = ChannelGuideCache(viewModelScope) { epgId, limit ->
        val provider = providerRepository.getActiveProvider()
        if (provider == null) emptyList() else epgRepository.getUpcomingForChannel(
            providerId = provider.id,
            epgId = epgId,
            epgOffsetHours = preferences.settings.first().epgOffsetHours,
            limit = limit
        )
    }

    /** Every reminder still to come. */
    val reminders: StateFlow<List<EpgReminderEntity>> = preferences.settings
        .map { it.activeProviderId }
        .distinctUntilChanged()
        .flatMapLatest {
            val provider = providerRepository.getActiveProvider()
            if (provider == null) flowOf(emptyList())
            else reminderScheduler.observeUpcoming(provider.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /** (channel stream id, program start) of every reminder still to come. */
    val reminderKeys: StateFlow<Set<Pair<Long, Long>>> = reminders
        .map { list -> list.map { it.channelStreamId to it.startEpochMs }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptySet())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            preferences.settings
                .map { it.activeProviderId to it.epgOffsetHours }
                .distinctUntilChanged()
                .drop(1)
                .collect { guides.clear() }
        }
        viewModelScope.launch {
            var syncing = false
            syncCoordinator.isEpgSyncing.collect { now ->
                if (syncing && !now) guides.invalidate()
                syncing = now
            }
        }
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
                                    null -> catalogRepository.observeChannels(provider.id)
                                        .gateDuringSync(syncCoordinator.isCatalogSyncing)
                                    LiveSpecialCategory.FAVORITES, LiveSpecialCategory.HISTORY -> flowOf(emptyList())
                                    else -> catalogRepository.observeChannels(provider.id, catId)
                                        .gateDuringSync(syncCoordinator.isCatalogSyncing)
                                }
                            },
                            userStateRepository.observeFavorites(provider.id, profileId),
                            userStateRepository.observeHistory(provider.id, profileId)
                        ) { channels, favs, history ->
                            ContentSnapshot(channels, favs, history)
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

                            _uiState.value.copy(
                                categories = visibleCats,
                                categoryCounts = curation.counts,
                                totalChannelCount = totalCount,
                                historyCount = nonFavHistoryIds.size,
                                lockedCategoryIds = curation.lockedCategoryIds,
                                lockedChannelIds = curation.lockedChannelIds,
                                selectedCategoryId = selCat,
                                groupedChannels = grouped,
                                favoriteIds = favIds,
                                hasParentalPin = settings.parentalPinHash.isNotBlank(),
                                isSessionUnlocked = isUnlocked,
                                isLoading = false
                            )
                        }.flowOn(Dispatchers.Default)
                    }
                }.collect { state ->
                    _uiState.value = state
                }
        }
    }

    fun selectCategory(categoryId: String?) {
        selectedCategory.value = categoryId
    }

    /** The category last asked for, which [uiState] may still be loading. */
    val requestedCategory: String? get() = selectedCategory.value

    private var guideOpened = false

    /** The first time the player opens the guide it starts on the playing channel's category. */
    fun openGuide(categoryId: String?) {
        if (guideOpened) return
        guideOpened = true
        selectCategory(categoryId)
    }

    fun cancelReminder(reminderId: Long) {
        viewModelScope.launch { reminderScheduler.cancelReminder(reminderId) }
    }

    /** What already aired on a catch-up channel and can still be replayed, newest first. */
    suspend fun pastPrograms(channel: ChannelEntity): List<ProgramEntity> {
        val provider = providerRepository.getActiveProvider() ?: return emptyList()
        val now = System.currentTimeMillis()
        val from = now - channel.catchupDays.coerceAtLeast(1) * 24L * 3_600_000L
        return epgRepository.getProgramsInRange(
            providerId = provider.id,
            epgIds = listOf(channel.epgChannelId),
            fromEpochMs = from,
            toEpochMs = now,
            epgOffsetHours = preferences.settings.first().epgOffsetHours
        )[channel.epgChannelId].orEmpty()
            .filter { it.endEpochMs <= now && it.startEpochMs >= from }
            .sortedByDescending { it.startEpochMs }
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

    /** Call right before opening the player, so zapping stays in the list on screen. */
    fun prepareZapList() {
        zapPlaylist.set(_uiState.value.groupedChannels.map { it.primary.streamId })
    }

    fun toggleReminder(channel: ChannelEntity, program: ProgramEntity) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val alreadyHad = channel.streamId to program.startEpochMs in reminderKeys.value
            val added = reminderScheduler.toggleReminder(
                providerId = provider.id,
                channelId = channel.streamId,
                channelName = channel.name,
                programTitle = program.title,
                startEpochMs = program.startEpochMs
            )
            _messages.tryEmit(
                when {
                    added -> "Lembrete agendado para 2 min antes do início."
                    alreadyHad -> "Lembrete cancelado."
                    else -> "Este programa já começou ou começa em menos de 2 minutos."
                }
            )
        }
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

    private data class CurationSnapshot(
        val categories: List<CategoryEntity>,
        val hiddenCategoryIds: Set<String>,
        val lockedCategoryIds: Set<String>,
        val lockedChannelIds: Set<Long>,
        val counts: Map<String, Int>
    )

    private data class ContentSnapshot(
        val channels: List<ChannelEntity>,
        val favorites: List<com.sintonia.iptv.data.local.FavoriteEntity>,
        val history: List<com.sintonia.iptv.data.local.WatchHistoryEntity>
    )
}
