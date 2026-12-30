package com.sintonia.iptv.ui.series

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.CollectionEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.SeriesEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.LibraryRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SyncRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.AudioTag
import com.sintonia.iptv.domain.catalog.NextEpisodeCta
import com.sintonia.iptv.domain.catalog.SeriesMarathonHelper
import com.sintonia.iptv.domain.catalog.VodSortOrder
import com.sintonia.iptv.domain.catalog.displayTitle
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.sync.gateDuringSync
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.CategorySidebar
import com.sintonia.iptv.ui.components.HistoryItemOptionsDialog
import com.sintonia.iptv.ui.components.FocusableCard
import com.sintonia.iptv.ui.components.MobileCategoryDropdown
import com.sintonia.iptv.ui.components.OnValueChanged
import com.sintonia.iptv.ui.components.PosterCard
import com.sintonia.iptv.ui.components.SidebarCategoryItem
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.movies.CollectionPickerDialog
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

object SeriesSpecialCategory {
    const val HISTORY = "__HISTORY__"
}

data class SeriesUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val categoryCounts: Map<String, Int> = emptyMap(),
    val totalSeriesCount: Int = 0,
    val historyCount: Int = 0,
    val selectedCategoryId: String? = null,
    val sortOrder: VodSortOrder = VodSortOrder.RECENT,
    val audioFilter: String? = null,
    val series: List<SeriesEntity> = emptyList(),
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SeriesViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val curationRepository: CurationRepository,
    private val userStateRepository: UserStateRepository,
    private val preferences: AppPreferences,
    private val syncCoordinator: CatalogSyncCoordinator
) : ViewModel() {

    private val _uiState = MutableStateFlow(SeriesUiState())
    val uiState: StateFlow<SeriesUiState> = _uiState.asStateFlow()

    private var activeProviderId: Long? = null
    private var hiddenCategoryIds: Set<String> = emptySet()
    private var watchedSeriesIds: List<Long> = emptyList()
    private var currentOffset = 0
    private var pageJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.settings.flatMapLatest { settings ->
                val provider = providerRepository.getActiveProvider()
                activeProviderId = provider?.id
                if (provider == null) {
                    flowOf(SeriesMetaSnapshot(emptyList(), emptySet(), emptyMap(), emptyList()))
                } else {
                    combine(
                        curationRepository.observeVisibleCategories(provider.id, settings.activeProfileId, ContentType.SERIES)
                            .gateDuringSync(syncCoordinator.isCatalogSyncing),
                        curationRepository.observeHiddenCategoryIds(provider.id, settings.activeProfileId, ContentType.SERIES),
                        catalogRepository.observeSeriesCountsByCategory(provider.id)
                            .gateDuringSync(syncCoordinator.isCatalogSyncing),
                        userStateRepository.observeHistory(provider.id, settings.activeProfileId)
                    ) { cats, hidden, counts, history ->
                        val histIds = history.mapNotNull { h ->
                            when {
                                h.contentType == ContentType.SERIES -> h.contentId
                                h.contentType == ContentType.EPISODE && h.parentSeriesId != 0L -> h.parentSeriesId
                                else -> null
                            }
                        }.distinct()
                        SeriesMetaSnapshot(cats, hidden, counts, histIds)
                    }.distinctUntilChanged()
                }
            }.collect { snap ->
                hiddenCategoryIds = snap.hidden
                watchedSeriesIds = snap.watchedIds
                val total = snap.categories.sumOf { snap.counts[it.categoryId] ?: 0 }
                _uiState.update {
                    it.copy(
                        categories = snap.categories,
                        categoryCounts = snap.counts,
                        totalSeriesCount = total,
                        historyCount = snap.watchedIds.size
                    )
                }
                reloadFirstPage(showSpinnerIfEmpty = _uiState.value.series.isEmpty(), keepDepth = true)
            }
        }
    }

    fun selectCategory(categoryId: String?) {
        if (_uiState.value.selectedCategoryId == categoryId) return
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
        reloadFirstPage(showSpinnerIfEmpty = false)
    }

    fun removeFromHistory(seriesId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.removeSeriesFromHistory(provider.id, seriesId, profileId)
        }
    }

    fun selectSort(order: VodSortOrder) {
        if (_uiState.value.sortOrder == order) return
        _uiState.update { it.copy(sortOrder = order) }
        reloadFirstPage(showSpinnerIfEmpty = false)
    }

    fun selectAudioFilter(audio: String?) {
        val next = if (_uiState.value.audioFilter == audio) null else audio
        _uiState.update { it.copy(audioFilter = next) }
        reloadFirstPage(showSpinnerIfEmpty = false)
    }

    fun loadNextPage() {
        val st = _uiState.value
        if (st.isLoading || st.isLoadingMore || !st.hasMore) return
        val pid = activeProviderId ?: return
        pageJob?.cancel()
        pageJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val nextBatch = withContext(Dispatchers.IO) {
                catalogRepository.querySeriesPaged(
                    providerId = pid,
                    categoryId = st.selectedCategoryId,
                    audioTag = st.audioFilter,
                    sortKey = st.sortOrder.name,
                    limit = PAGE_SIZE,
                    offset = currentOffset
                )
            }
            currentOffset += nextBatch.size
            val visible = nextBatch.filter { it.categoryId !in hiddenCategoryIds }
            _uiState.update { cur ->
                cur.copy(
                    series = (cur.series + visible).distinctBy { it.seriesId },
                    hasMore = nextBatch.size == PAGE_SIZE,
                    isLoadingMore = false
                )
            }
        }
    }

    /** [keepDepth] reloads as many items as were already paged in, so the grid keeps its position. */
    private fun reloadFirstPage(showSpinnerIfEmpty: Boolean, keepDepth: Boolean = false) {
        val pid = activeProviderId
        if (pid == null) {
            _uiState.update { it.copy(series = emptyList(), isLoading = false, hasMore = false) }
            return
        }
        val st = _uiState.value
        val pageLimit = if (keepDepth) maxOf(PAGE_SIZE, currentOffset) else PAGE_SIZE
        pageJob?.cancel()
        pageJob = viewModelScope.launch {
            if (!keepDepth) currentOffset = 0
            if (showSpinnerIfEmpty) {
                _uiState.update { it.copy(isLoading = true, isLoadingMore = false) }
            }
            if (st.selectedCategoryId == SeriesSpecialCategory.HISTORY) {
                val histSeries = withContext(Dispatchers.IO) {
                    val byId = catalogRepository.getSeriesByIds(pid, watchedSeriesIds).associateBy { it.seriesId }
                    watchedSeriesIds.mapNotNull { byId[it] }
                        .filter { it.categoryId !in hiddenCategoryIds }
                        .filter { st.audioFilter == null || it.audioTag == st.audioFilter }
                }
                _uiState.update { cur ->
                    cur.copy(
                        series = histSeries,
                        hasMore = false,
                        isLoading = false,
                        isLoadingMore = false
                    )
                }
                return@launch
            }
            val firstBatch = withContext(Dispatchers.IO) {
                catalogRepository.querySeriesPaged(
                    providerId = pid,
                    categoryId = st.selectedCategoryId,
                    audioTag = st.audioFilter,
                    sortKey = st.sortOrder.name,
                    limit = pageLimit,
                    offset = 0
                )
            }
            currentOffset = firstBatch.size
            val visible = firstBatch.filter { it.categoryId !in hiddenCategoryIds }
            _uiState.update { cur ->
                cur.copy(
                    series = visible,
                    hasMore = firstBatch.size == pageLimit,
                    isLoading = false,
                    isLoadingMore = false
                )
            }
        }
    }

    private data class SeriesMetaSnapshot(
        val categories: List<CategoryEntity>,
        val hidden: Set<String>,
        val counts: Map<String, Int>,
        val watchedIds: List<Long>
    )

    companion object {
        const val PAGE_SIZE = 60
    }
}

@Composable
fun SeriesScreen(
    onOpenSeries: (Long) -> Unit,
    viewModel: SeriesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    var historyOptionsSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    val isPhoneLandscape = !isTv && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val showSidebar = isTv || isPhoneLandscape
    val gridState = rememberLazyGridState()

    OnValueChanged("${state.selectedCategoryId}|${state.sortOrder}|${state.audioFilter}") {
        gridState.scrollToItem(0)
    }

    // TV: first Back returns the cursor to the categories, the next one opens the sidebar
    var contentHasFocus by remember { mutableStateOf(false) }
    var categoryFocusRequest by remember { mutableIntStateOf(0) }
    BackHandler(enabled = isTv && contentHasFocus) { categoryFocusRequest++ }

    val sidebarItems = remember(state.categories, state.categoryCounts, state.totalSeriesCount, state.historyCount) {
        buildList {
            add(
                SidebarCategoryItem(
                    id = SeriesSpecialCategory.HISTORY,
                    label = "Histórico",
                    count = state.historyCount,
                    icon = Icons.Rounded.History
                )
            )
            add(SidebarCategoryItem(id = null, label = "Todas as séries", count = state.totalSeriesCount))
            state.categories.forEach { cat ->
                add(SidebarCategoryItem(id = cat.categoryId, label = cat.name, count = state.categoryCounts[cat.categoryId]))
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
    ) {
        if (showSidebar) {
            CategorySidebar(
                title = "Séries",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = viewModel::selectCategory,
                compact = isPhoneLandscape,
                focusSelectedRequest = categoryFocusRequest
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { contentHasFocus = it.hasFocus }
                .focusGroup()
        ) {
            if (!showSidebar) {
                MobileCategoryDropdown(
                    title = "Séries",
                    items = sidebarItems,
                    selectedId = state.selectedCategoryId,
                    onSelect = viewModel::selectCategory
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (isTv) 14.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(VodSortOrder.entries) { order ->
                    CategoryPill(
                        label = order.label,
                        selected = state.sortOrder == order,
                        onClick = { viewModel.selectSort(order) }
                    )
                }
                items(listOf(AudioTag.DUBLADO, AudioTag.LEGENDADO, AudioTag.DUAL)) { tag ->
                    CategoryPill(
                        label = tag,
                        selected = state.audioFilter == tag,
                        onClick = { viewModel.selectAudioFilter(tag) }
                    )
                }
            }

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else if (state.series.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nenhuma série encontrada.", color = SintoniaColors.TextSecondary)
                }
            } else {
                LaunchedEffect(gridState, state.hasMore, state.isLoadingMore) {
                    if (!state.hasMore || state.isLoadingMore) return@LaunchedEffect
                    snapshotFlow {
                        val info = gridState.layoutInfo
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val total = info.totalItemsCount
                        total > 0 && lastVisible >= total - 16
                    }
                        .distinctUntilChanged()
                        .collect { nearEnd ->
                            if (nearEnd) viewModel.loadNextPage()
                        }
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(state.series, key = { _, s -> s.seriesId }) { _, item ->
                        val yearText = if (item.detectedYear > 0) item.detectedYear.toString() else item.releaseDate.take(4)
                        val sub = remember(yearText, item.genre) {
                            listOf(yearText, item.genre).filter { it.isNotBlank() }.joinToString(" • ")
                        }
                        val badge = remember(item.qualityTag, item.audioTag) {
                            listOf(item.qualityTag, item.audioTag).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { null }
                        }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            PosterCard(
                                title = item.displayTitle(),
                                subtitle = sub,
                                badge = badge,
                                posterUrl = item.posterUrl,
                                rating = item.rating,
                                onClick = { onOpenSeries(item.seriesId) },
                                onLongClick = if (state.selectedCategoryId == SeriesSpecialCategory.HISTORY) {
                                    { historyOptionsSeries = item }
                                } else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.selectedCategoryId == SeriesSpecialCategory.HISTORY && !isTv) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xCC0E1118),
                                    border = BorderStroke(1.dp, SintoniaColors.Border),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(30.dp)
                                        .clickable { viewModel.removeFromHistory(item.seriesId) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remover do histórico",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    historyOptionsSeries?.let { series ->
        HistoryItemOptionsDialog(
            title = series.displayTitle(),
            onOpen = { onOpenSeries(series.seriesId) },
            onRemove = { viewModel.removeFromHistory(series.seriesId) },
            onDismiss = { historyOptionsSeries = null }
        )
    }
}

data class SeriesDetailUiState(
    val series: SeriesEntity? = null,
    val episodes: List<EpisodeEntity> = emptyList(),
    val selectedSeason: Int = 1,
    val historyByEpisodeId: Map<Long, WatchHistoryEntity> = emptyMap(),
    val nextEpisodeCta: NextEpisodeCta? = null,
    val isFavorite: Boolean = false,
    val isInWatchlist: Boolean = false,
    val collections: List<CollectionEntity> = emptyList(),
    val memberCollectionUuids: Set<String> = emptySet(),
    val isLoadingEpisodes: Boolean = true
)

@HiltViewModel
class SeriesDetailViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val syncRepository: SyncRepository,
    private val userStateRepository: UserStateRepository,
    private val libraryRepository: LibraryRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SeriesDetailUiState())
    val uiState: StateFlow<SeriesDetailUiState> = _uiState.asStateFlow()

    fun load(seriesId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val series = catalogRepository.observeSeriesById(provider.id, seriesId).first()
            val fav = userStateRepository.observeIsFavorite(provider.id, ContentType.SERIES, seriesId, profileId).first()
            val inList = libraryRepository.observeIsInWatchlist(provider.id, profileId, ContentType.SERIES, seriesId).first()
            val cols = libraryRepository.observeCollections(profileId).first()
            val memberships = libraryRepository.observeCollectionUuidsForContent(provider.id, ContentType.SERIES, seriesId)
                .first().map { it.collectionUuid }.toSet()
            val history = userStateRepository.observeHistory(provider.id, profileId).first()
                .filter { it.contentType == ContentType.EPISODE && it.parentSeriesId == seriesId }
                .associateBy { it.contentId }

            _uiState.update {
                it.copy(
                    series = series,
                    isFavorite = fav,
                    isInWatchlist = inList,
                    collections = cols,
                    memberCollectionUuids = memberships,
                    historyByEpisodeId = history
                )
            }

            val eps = syncRepository.loadSeriesEpisodes(provider.id, seriesId)
            val cta = SeriesMarathonHelper.resolveNextEpisodeCta(eps, history)
            val defaultSeason = cta?.episode?.seasonNumber ?: eps.map { it.seasonNumber }.minOrNull() ?: 1
            _uiState.update {
                it.copy(
                    episodes = eps,
                    selectedSeason = defaultSeason,
                    nextEpisodeCta = cta,
                    isLoadingEpisodes = false
                )
            }
        }
    }

    fun selectSeason(season: Int) {
        _uiState.update { it.copy(selectedSeason = season) }
    }

    fun toggleFavorite(seriesId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val fav = userStateRepository.toggleFavorite(provider.id, ContentType.SERIES, seriesId, profileId)
            _uiState.update { it.copy(isFavorite = fav) }
        }
    }

    fun toggleWatchlist(seriesId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val nowIn = libraryRepository.toggleWatchlist(provider.id, profileId, ContentType.SERIES, seriesId)
            _uiState.update { it.copy(isInWatchlist = nowIn) }
        }
    }

    fun toggleEpisodeWatched(ep: EpisodeEntity) {
        val series = _uiState.value.series ?: return
        val currentlyCompleted = SeriesMarathonHelper.isEpisodeCompleted(_uiState.value.historyByEpisodeId[ep.episodeId])
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.markWatched(
                providerId = provider.id,
                contentType = ContentType.EPISODE,
                contentId = ep.episodeId,
                parentSeriesId = series.seriesId,
                title = "${series.displayTitle()} • T${ep.seasonNumber}E${ep.episodeNumber}",
                posterUrl = ep.posterUrl.ifBlank { series.posterUrl },
                categoryId = series.categoryId,
                genre = series.genre,
                completed = !currentlyCompleted,
                profileId = profileId
            )
            refreshHistory(provider.id, profileId, series.seriesId)
        }
    }

    fun markSeasonWatched(season: Int) {
        val series = _uiState.value.series ?: return
        val eps = _uiState.value.episodes.filter { it.seasonNumber == season }
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            eps.forEach { ep ->
                userStateRepository.markWatched(
                    providerId = provider.id,
                    contentType = ContentType.EPISODE,
                    contentId = ep.episodeId,
                    parentSeriesId = series.seriesId,
                    title = "${series.displayTitle()} • T${ep.seasonNumber}E${ep.episodeNumber}",
                    posterUrl = ep.posterUrl.ifBlank { series.posterUrl },
                    categoryId = series.categoryId,
                    genre = series.genre,
                    completed = true,
                    profileId = profileId
                )
            }
            refreshHistory(provider.id, profileId, series.seriesId)
        }
    }

    fun createCollectionAndAdd(name: String, seriesId: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val uuid = libraryRepository.createCollection(profileId, name)
            libraryRepository.toggleItemInCollection(uuid, provider.id, ContentType.SERIES, seriesId)
            refreshCollections(provider.id, profileId, seriesId)
        }
    }

    fun toggleInCollection(collectionUuid: String, seriesId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            libraryRepository.toggleItemInCollection(collectionUuid, provider.id, ContentType.SERIES, seriesId)
            refreshCollections(provider.id, profileId, seriesId)
        }
    }

    private suspend fun refreshHistory(providerId: Long, profileId: Long, seriesId: Long) {
        val history = userStateRepository.observeHistory(providerId, profileId).first()
            .filter { it.contentType == ContentType.EPISODE && it.parentSeriesId == seriesId }
            .associateBy { it.contentId }
        val cta = SeriesMarathonHelper.resolveNextEpisodeCta(_uiState.value.episodes, history)
        _uiState.update { it.copy(historyByEpisodeId = history, nextEpisodeCta = cta) }
    }

    private suspend fun refreshCollections(providerId: Long, profileId: Long, seriesId: Long) {
        val cols = libraryRepository.observeCollections(profileId).first()
        val memberships = libraryRepository.observeCollectionUuidsForContent(providerId, ContentType.SERIES, seriesId)
            .first().map { it.collectionUuid }.toSet()
        _uiState.update { it.copy(collections = cols, memberCollectionUuids = memberships) }
    }
}

@Composable
fun SeriesDetailScreen(
    seriesId: Long,
    onBack: () -> Unit,
    onPlayEpisode: (episodeId: Long, seriesId: Long) -> Unit,
    viewModel: SeriesDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    var showCollectionsDialog by remember { mutableStateOf(false) }
    var episodeOptionsTarget by remember { mutableStateOf<Pair<EpisodeEntity, Boolean>?>(null) }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(seriesId) { viewModel.load(seriesId) }

    val series = state.series
    if (series == null) {
        Box(Modifier.fillMaxSize().background(SintoniaColors.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    LaunchedEffect(state.nextEpisodeCta?.episode?.episodeId) {
        if (isTv && state.nextEpisodeCta != null) {
            runCatching { playFocusRequester.requestFocus() }
        }
    }

    val seasons = state.episodes.map { it.seasonNumber }.distinct().sorted()
    val visibleEpisodes = state.episodes.filter { it.seasonNumber == state.selectedSeason }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        item(key = "header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(SintoniaColors.SurfaceElevated)
            ) {
                val bg = series.backdropUrl.ifBlank { series.posterUrl }
                if (bg.isNotBlank()) {
                    val req = remember(bg) { SintoniaImages.hero(context, bg) }
                    AsyncImage(
                        model = req,
                        contentDescription = series.displayTitle(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0x66000000),
                                1f to SintoniaColors.Background
                            )
                        )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(series.displayTitle(), style = MaterialTheme.typography.displaySmall, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (series.rating > 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = SintoniaColors.Warning, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(String.format(Locale.US, "%.1f", series.rating), color = Color.White)
                        }
                    }
                    if (series.genre.isNotBlank()) {
                        Text(series.genre, color = SintoniaColors.TextSecondary)
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    state.nextEpisodeCta?.let { cta ->
                        item {
                            TvPrimaryButton(
                                label = cta.label,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { onPlayEpisode(cta.episode.episodeId, series.seriesId) },
                                modifier = Modifier.focusRequester(playFocusRequester)
                            )
                        }
                    }
                    item {
                        TvSecondaryButton(
                            label = if (state.isInWatchlist) "Na Minha Lista" else "Minha Lista",
                            icon = if (state.isInWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            onClick = { viewModel.toggleWatchlist(series.seriesId) }
                        )
                    }
                    item {
                        TvSecondaryButton(
                            label = if (state.isFavorite) "Favorito" else "Favoritar",
                            icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            iconTint = if (state.isFavorite) SintoniaColors.LiveRed else Color.White,
                            onClick = { viewModel.toggleFavorite(series.seriesId) }
                        )
                    }
                    item {
                        TvSecondaryButton(
                            label = "Coleções",
                            icon = Icons.Rounded.Folder,
                            onClick = { showCollectionsDialog = true }
                        )
                    }
                    if (series.youtubeTrailer.isNotBlank()) {
                        item {
                            TvSecondaryButton(
                                label = "Trailer",
                                icon = Icons.Rounded.SmartDisplay,
                                iconTint = SintoniaColors.Secondary,
                                onClick = {
                                    val url = if (series.youtubeTrailer.startsWith("http")) series.youtubeTrailer
                                    else "https://www.youtube.com/watch?v=${series.youtubeTrailer}"
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }
                            )
                        }
                    }
                }
                if (series.plot.isNotBlank()) {
                    Text(series.plot, style = MaterialTheme.typography.bodyLarge, color = SintoniaColors.TextSecondary)
                }
                if (series.cast.isNotBlank()) {
                    Text("Elenco: ${series.cast}", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextMuted)
                }
            }
        }

        if (seasons.isNotEmpty()) {
            item(key = "seasons") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(seasons) { s ->
                            CategoryPill(
                                label = "Temporada $s",
                                selected = state.selectedSeason == s,
                                onClick = { viewModel.selectSeason(s) }
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    TvSecondaryButton(
                        label = "Marcar T${state.selectedSeason}",
                        icon = Icons.Rounded.CheckCircleOutline,
                        onClick = { viewModel.markSeasonWatched(state.selectedSeason) }
                    )
                }
            }
        }

        if (state.isLoadingEpisodes) {
            item(key = "loading_eps") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        } else {
            items(visibleEpisodes, key = { it.episodeId }) { ep ->
                val hist = state.historyByEpisodeId[ep.episodeId]
                val completed = SeriesMarathonHelper.isEpisodeCompleted(hist)
                val progress = if (hist != null && hist.durationMs > 0L) {
                    (hist.positionMs.toFloat() / hist.durationMs).coerceIn(0f, 1f)
                } else null
                val thumbReq = remember(ep.posterUrl) {
                    if (ep.posterUrl.isNotBlank()) SintoniaImages.landscape(context, ep.posterUrl) else null
                }

                var epLongPressConsumed by remember(ep.episodeId) { mutableStateOf(false) }
                FocusableCard(
                    onClick = { onPlayEpisode(ep.episodeId, series.seriesId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 5.dp)
                        .then(
                            if (isTv) {
                                Modifier.onPreviewKeyEvent { keyEvent ->
                                    val key = keyEvent.key
                                    val isConfirmKey = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
                                    when {
                                        isConfirmKey && keyEvent.type == KeyEventType.KeyDown -> {
                                            val native = keyEvent.nativeKeyEvent
                                            if (native.repeatCount == 0) {
                                                epLongPressConsumed = false
                                                false
                                            } else if (!epLongPressConsumed && (native.isLongPress || native.repeatCount >= 1)) {
                                                epLongPressConsumed = true
                                                episodeOptionsTarget = ep to completed
                                                true
                                            } else {
                                                epLongPressConsumed
                                            }
                                        }
                                        isConfirmKey && keyEvent.type == KeyEventType.KeyUp && epLongPressConsumed -> {
                                            epLongPressConsumed = false
                                            true
                                        }
                                        else -> false
                                    }
                                }
                            } else Modifier
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 104.dp, height = 62.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SintoniaColors.SurfaceHighlight)
                        ) {
                            if (thumbReq != null) {
                                AsyncImage(
                                    model = thumbReq,
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "E${ep.episodeNumber} • ${ep.title}",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ep.plot.isNotBlank()) {
                                Text(
                                    text = ep.plot,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SintoniaColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (progress != null && progress > 0.02f && !completed) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = Color.White,
                                    trackColor = SintoniaColors.SurfaceHighlight,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                        if (isTv) {
                            // Keep episode row single-focus-stop on TV (no nested button stealing D-pad)
                            if (completed) {
                                Spacer(Modifier.width(10.dp))
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Assistido",
                                    tint = SintoniaColors.Success
                                )
                            }
                        } else {
                            IconButton(onClick = { viewModel.toggleEpisodeWatched(ep) }) {
                                Icon(
                                    imageVector = if (completed) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                                    contentDescription = "Marcar como assistido",
                                    tint = if (completed) SintoniaColors.Success else SintoniaColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCollectionsDialog) {
        CollectionPickerDialog(
            collections = state.collections,
            selectedUuids = state.memberCollectionUuids,
            onToggle = { uuid -> viewModel.toggleInCollection(uuid, series.seriesId) },
            onCreate = { name -> viewModel.createCollectionAndAdd(name, series.seriesId) },
            onDismiss = { showCollectionsDialog = false }
        )
    }

    episodeOptionsTarget?.let { (targetEp, isCompleted) ->
        EpisodeWatchedDialog(
            title = "E${targetEp.episodeNumber} • ${targetEp.title}",
            isCompleted = isCompleted,
            onToggleWatched = { viewModel.toggleEpisodeWatched(targetEp) },
            onDismiss = { episodeOptionsTarget = null }
        )
    }
}

@Composable
private fun EpisodeWatchedDialog(
    title: String,
    isCompleted: Boolean,
    onToggleWatched: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTv = LocalIsTv.current
    val actionFocus = remember { FocusRequester() }
    // Guard against trailing KeyDown repeats and KeyUp from the long-press OK that opened this dialog
    var readyForConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (isTv) {
            runCatching { actionFocus.requestFocus() }
        }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF5121216),
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier.onPreviewKeyEvent { keyEvent ->
                val key = keyEvent.key
                val isConfirmKey = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
                if (!isConfirmKey) return@onPreviewKeyEvent false
                when (keyEvent.type) {
                    KeyEventType.KeyDown -> {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            readyForConfirm = true
                            false
                        } else {
                            !readyForConfirm
                        }
                    }
                    KeyEventType.KeyUp -> !readyForConfirm
                    else -> false
                }
            }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TvSecondaryButton(
                    label = if (isCompleted) "Desmarcar como assistido" else "Marcar como assistido",
                    icon = if (isCompleted) Icons.Rounded.CheckCircleOutline else Icons.Rounded.CheckCircle,
                    iconTint = if (isCompleted) SintoniaColors.TextSecondary else SintoniaColors.Success,
                    onClick = {
                        onDismiss()
                        onToggleWatched()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(actionFocus)
                )
            }
        }
    }
}
