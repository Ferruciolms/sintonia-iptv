package com.sintonia.iptv.ui.movies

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.onFocusChanged
import com.sintonia.iptv.ui.components.OnValueChanged
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.CollectionEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.CurationRepository
import com.sintonia.iptv.data.repository.LibraryRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SyncRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.AudioTag
import com.sintonia.iptv.domain.catalog.VodSortOrder
import com.sintonia.iptv.domain.catalog.displayTitle
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.sync.gateDuringSync
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.CategorySidebar
import com.sintonia.iptv.ui.components.HistoryItemOptionsDialog
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.MobileCategoryDropdown
import com.sintonia.iptv.ui.components.PosterCard
import com.sintonia.iptv.ui.components.SidebarCategoryItem
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.TvSelectableDialogRow
import com.sintonia.iptv.ui.components.vodGridCells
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

object MovieSpecialCategory {
    const val HISTORY = "__HISTORY__"
}

data class MoviesUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val categoryCounts: Map<String, Int> = emptyMap(),
    val totalMovieCount: Int = 0,
    val historyCount: Int = 0,
    val selectedCategoryId: String? = null,
    val sortOrder: VodSortOrder = VodSortOrder.RECENT,
    val audioFilter: String? = null,
    val movies: List<MovieEntity> = emptyList(),
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MoviesViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val curationRepository: CurationRepository,
    private val userStateRepository: UserStateRepository,
    private val preferences: AppPreferences,
    private val syncCoordinator: CatalogSyncCoordinator
) : ViewModel() {

    private val _uiState = MutableStateFlow(MoviesUiState())
    val uiState: StateFlow<MoviesUiState> = _uiState.asStateFlow()

    private var activeProviderId: Long? = null
    private var hiddenCategoryIds: Set<String> = emptySet()
    private var watchedMovieIds: List<Long> = emptyList()
    private var currentOffset = 0
    private var pageJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.settings.flatMapLatest { settings ->
                val provider = providerRepository.getActiveProvider()
                activeProviderId = provider?.id
                if (provider == null) {
                    flowOf(MovieMetaSnapshot(emptyList(), emptySet(), emptyMap(), emptyList()))
                } else {
                    combine(
                        curationRepository.observeVisibleCategories(provider.id, settings.activeProfileId, ContentType.MOVIE)
                            .gateDuringSync(syncCoordinator.isCatalogSyncing),
                        curationRepository.observeHiddenCategoryIds(provider.id, settings.activeProfileId, ContentType.MOVIE),
                        catalogRepository.observeMovieCountsByCategory(provider.id)
                            .gateDuringSync(syncCoordinator.isCatalogSyncing),
                        userStateRepository.observeHistory(provider.id, settings.activeProfileId)
                    ) { cats, hidden, counts, history ->
                        val histIds = history
                            .filter { it.contentType == ContentType.MOVIE }
                            .map { it.contentId }
                            .distinct()
                        MovieMetaSnapshot(cats, hidden, counts, histIds)
                    }.distinctUntilChanged()
                }
            }.collect { snap ->
                hiddenCategoryIds = snap.hidden
                watchedMovieIds = snap.watchedIds
                val total = snap.categories.sumOf { snap.counts[it.categoryId] ?: 0 }
                _uiState.update {
                    it.copy(
                        categories = snap.categories,
                        categoryCounts = snap.counts,
                        totalMovieCount = total,
                        historyCount = snap.watchedIds.size
                    )
                }
                // Silent refresh when movies are already visible so catalog sync NEVER flashes a spinner!
                reloadFirstPage(showSpinnerIfEmpty = _uiState.value.movies.isEmpty(), keepDepth = true)
            }
        }
    }

    fun selectCategory(categoryId: String?) {
        if (_uiState.value.selectedCategoryId == categoryId) return
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
        reloadFirstPage(showSpinnerIfEmpty = false)
    }

    fun removeFromHistory(movieId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.removeHistoryItem(provider.id, ContentType.MOVIE, movieId, profileId)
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
                catalogRepository.queryMoviesPaged(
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
                    movies = (cur.movies + visible).distinctBy { it.streamId },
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
            _uiState.update { it.copy(movies = emptyList(), isLoading = false, hasMore = false) }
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
            if (st.selectedCategoryId == MovieSpecialCategory.HISTORY) {
                val histMovies = withContext(Dispatchers.IO) {
                    val byId = catalogRepository.getMoviesByIds(pid, watchedMovieIds).associateBy { it.streamId }
                    watchedMovieIds.mapNotNull { byId[it] }
                        .filter { it.categoryId !in hiddenCategoryIds }
                        .filter { st.audioFilter == null || it.audioTag == st.audioFilter }
                }
                _uiState.update { cur ->
                    cur.copy(
                        movies = histMovies,
                        hasMore = false,
                        isLoading = false,
                        isLoadingMore = false
                    )
                }
                return@launch
            }
            val firstBatch = withContext(Dispatchers.IO) {
                catalogRepository.queryMoviesPaged(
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
                    movies = visible,
                    hasMore = firstBatch.size == pageLimit,
                    isLoading = false,
                    isLoadingMore = false
                )
            }
        }
    }

    private data class MovieMetaSnapshot(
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
fun MoviesScreen(
    onOpenMovie: (Long) -> Unit,
    viewModel: MoviesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    var historyOptionsMovie by remember { mutableStateOf<MovieEntity?>(null) }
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

    val sidebarItems = remember(state.categories, state.categoryCounts, state.totalMovieCount, state.historyCount) {
        buildList {
            add(
                SidebarCategoryItem(
                    id = MovieSpecialCategory.HISTORY,
                    label = "Histórico",
                    count = state.historyCount,
                    icon = Icons.Rounded.History
                )
            )
            add(SidebarCategoryItem(id = null, label = "Todos os filmes", count = state.totalMovieCount))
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
                title = "Filmes",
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
                    title = "Filmes",
                    items = sidebarItems,
                    selectedId = state.selectedCategoryId,
                    onSelect = viewModel::selectCategory
                )
            }

            // Compact Sort & Audio Filter Bar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (isTv) 8.dp else 6.dp),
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
            } else if (state.movies.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nenhum filme encontrado com os filtros atuais.", color = SintoniaColors.TextSecondary)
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
                    columns = vodGridCells(isTv),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(state.movies, key = { _, m -> m.streamId }) { _, movie ->
                        val yearText = if (movie.detectedYear > 0) movie.detectedYear.toString() else movie.releaseDate.take(4)
                        val sub = remember(yearText, movie.genre) {
                            listOf(yearText, movie.genre).filter { it.isNotBlank() }.joinToString(" • ")
                        }
                        val badge = remember(movie.qualityTag, movie.audioTag) {
                            listOf(movie.qualityTag, AudioTag.badgeLabel(movie.audioTag)).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { null }
                        }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            PosterCard(
                                title = movie.displayTitle(),
                                subtitle = sub,
                                badge = badge,
                                posterUrl = movie.posterUrl,
                                rating = movie.rating,
                                onClick = { onOpenMovie(movie.streamId) },
                                onLongClick = if (state.selectedCategoryId == MovieSpecialCategory.HISTORY) {
                                    { historyOptionsMovie = movie }
                                } else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.selectedCategoryId == MovieSpecialCategory.HISTORY && !isTv) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xCC0E1118),
                                    border = BorderStroke(1.dp, SintoniaColors.Border),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(30.dp)
                                        .clickable { viewModel.removeFromHistory(movie.streamId) }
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

    historyOptionsMovie?.let { movie ->
        HistoryItemOptionsDialog(
            title = movie.displayTitle(),
            onOpen = { onOpenMovie(movie.streamId) },
            onRemove = { viewModel.removeFromHistory(movie.streamId) },
            onDismiss = { historyOptionsMovie = null }
        )
    }
}

data class MovieDetailUiState(
    val movie: MovieEntity? = null,
    val history: WatchHistoryEntity? = null,
    val isFavorite: Boolean = false,
    val isInWatchlist: Boolean = false,
    val isWatched: Boolean = false,
    val collections: List<CollectionEntity> = emptyList(),
    val memberCollectionUuids: Set<String> = emptySet(),
    val isLoading: Boolean = true
)

@HiltViewModel
class MovieDetailViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val syncRepository: SyncRepository,
    private val userStateRepository: UserStateRepository,
    private val libraryRepository: LibraryRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(MovieDetailUiState())
    val uiState: StateFlow<MovieDetailUiState> = _uiState.asStateFlow()

    fun load(movieId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val cached = catalogRepository.getMovie(provider.id, movieId)
            val hist = userStateRepository.getHistoryItem(provider.id, ContentType.MOVIE, movieId, profileId)
            val fav = userStateRepository.observeIsFavorite(provider.id, ContentType.MOVIE, movieId, profileId).first()
            val inList = libraryRepository.observeIsInWatchlist(provider.id, profileId, ContentType.MOVIE, movieId).first()
            val cols = libraryRepository.observeCollections(profileId).first()
            val memberships = libraryRepository.observeCollectionUuidsForContent(provider.id, ContentType.MOVIE, movieId)
                .first().map { it.collectionUuid }.toSet()
            val watched = hist?.isCompleted == true ||
                (hist != null && hist.durationMs > 0L && hist.positionMs.toFloat() / hist.durationMs >= 0.92f)

            _uiState.value = MovieDetailUiState(
                movie = cached,
                history = hist,
                isFavorite = fav,
                isInWatchlist = inList,
                isWatched = watched,
                collections = cols,
                memberCollectionUuids = memberships,
                isLoading = false
            )

            val enriched = syncRepository.loadMovieDetails(provider.id, movieId)
            if (enriched != null) {
                _uiState.update { it.copy(movie = enriched) }
            }
        }
    }

    fun toggleFavorite(movieId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val isFav = userStateRepository.toggleFavorite(provider.id, ContentType.MOVIE, movieId, profileId)
            _uiState.update { it.copy(isFavorite = isFav) }
        }
    }

    fun toggleWatchlist(movieId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val nowIn = libraryRepository.toggleWatchlist(provider.id, profileId, ContentType.MOVIE, movieId)
            _uiState.update { it.copy(isInWatchlist = nowIn) }
        }
    }

    fun toggleWatched() {
        val movie = _uiState.value.movie ?: return
        val nextCompleted = !_uiState.value.isWatched
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            userStateRepository.markWatched(
                providerId = provider.id,
                contentType = ContentType.MOVIE,
                contentId = movie.streamId,
                title = movie.displayTitle(),
                posterUrl = movie.posterUrl,
                categoryId = movie.categoryId,
                genre = movie.genre,
                completed = nextCompleted,
                profileId = profileId
            )
            _uiState.update { it.copy(isWatched = nextCompleted) }
        }
    }

    fun createCollectionAndAdd(name: String, movieId: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            val uuid = libraryRepository.createCollection(profileId, name)
            libraryRepository.toggleItemInCollection(uuid, provider.id, ContentType.MOVIE, movieId)
            refreshCollections(provider.id, profileId, movieId)
        }
    }

    fun toggleInCollection(collectionUuid: String, movieId: Long) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            libraryRepository.toggleItemInCollection(collectionUuid, provider.id, ContentType.MOVIE, movieId)
            refreshCollections(provider.id, profileId, movieId)
        }
    }

    private suspend fun refreshCollections(providerId: Long, profileId: Long, movieId: Long) {
        val cols = libraryRepository.observeCollections(profileId).first()
        val memberships = libraryRepository.observeCollectionUuidsForContent(providerId, ContentType.MOVIE, movieId)
            .first().map { it.collectionUuid }.toSet()
        _uiState.update { it.copy(collections = cols, memberCollectionUuids = memberships) }
    }
}

@Composable
fun MovieDetailScreen(
    movieId: Long,
    onBack: () -> Unit,
    onPlayMovie: (Long) -> Unit,
    viewModel: MovieDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    var showCollectionsDialog by remember { mutableStateOf(false) }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(movieId) { viewModel.load(movieId) }

    val movie = state.movie
    if (movie == null) {
        Box(Modifier.fillMaxSize().background(SintoniaColors.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    LaunchedEffect(movie.streamId) {
        if (isTv) runCatching { playFocusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SintoniaColors.Background)
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(SintoniaColors.SurfaceElevated)
        ) {
            val bg = movie.backdropUrl.ifBlank { movie.posterUrl }
            if (bg.isNotBlank()) {
                val req = remember(bg) { SintoniaImages.hero(context, bg) }
                AsyncImage(
                    model = req,
                    contentDescription = movie.displayTitle(),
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
                            0.55f to Color(0x44000000),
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(movie.displayTitle(), style = MaterialTheme.typography.displaySmall, color = Color.White)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (movie.rating > 0.0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = SintoniaColors.Warning, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(String.format(Locale.US, "%.1f", movie.rating), color = Color.White)
                    }
                }
                val year = if (movie.detectedYear > 0) movie.detectedYear.toString() else movie.releaseDate.take(4)
                if (year.isNotBlank()) Text(year, color = SintoniaColors.TextSecondary)
                if (movie.durationSecs > 0) Text("${movie.durationSecs / 60} min", color = SintoniaColors.TextSecondary)
                if (movie.audioTag.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(6.dp), color = SintoniaColors.SurfaceElevated) {
                        Text(AudioTag.badgeLabel(movie.audioTag), style = MaterialTheme.typography.labelSmall, color = SintoniaColors.Secondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                if (movie.genre.isNotBlank()) {
                    Text(movie.genre, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextSecondary)
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                item {
                    val resumeMs = state.history?.takeIf {
                        !it.isCompleted && it.durationMs > 0L && (it.positionMs.toFloat() / it.durationMs) in 0.03f..0.92f
                    }?.positionMs ?: 0L

                    TvPrimaryButton(
                        label = if (resumeMs > 0L) "Continuar de ${Formatters.formatDurationMs(resumeMs)}" else "Assistir agora",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { onPlayMovie(movie.streamId) },
                        modifier = Modifier.focusRequester(playFocusRequester)
                    )
                }
                item {
                    TvSecondaryButton(
                        label = if (state.isInWatchlist) "Na Minha Lista" else "Minha Lista",
                        icon = if (state.isInWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        onClick = { viewModel.toggleWatchlist(movie.streamId) }
                    )
                }
                item {
                    TvSecondaryButton(
                        label = if (state.isFavorite) "Favorito" else "Favoritar",
                        icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        iconTint = if (state.isFavorite) SintoniaColors.LiveRed else Color.White,
                        onClick = { viewModel.toggleFavorite(movie.streamId) }
                    )
                }
                item {
                    TvSecondaryButton(
                        label = "Coleções",
                        icon = Icons.Rounded.Folder,
                        onClick = { showCollectionsDialog = true }
                    )
                }
                item {
                    TvSecondaryButton(
                        label = if (state.isWatched) "Assistido" else "Marcar assistido",
                        icon = if (state.isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
                        iconTint = if (state.isWatched) SintoniaColors.Success else Color.White,
                        onClick = viewModel::toggleWatched
                    )
                }
                if (movie.youtubeTrailer.isNotBlank()) {
                    item {
                        TvSecondaryButton(
                            label = "Trailer",
                            icon = Icons.Rounded.SmartDisplay,
                            iconTint = SintoniaColors.Secondary,
                            onClick = {
                                val url = if (movie.youtubeTrailer.startsWith("http")) movie.youtubeTrailer
                                else "https://www.youtube.com/watch?v=${movie.youtubeTrailer}"
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            }
                        )
                    }
                }
            }

            if (movie.plot.isNotBlank()) {
                Text("Sinopse", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(movie.plot, style = MaterialTheme.typography.bodyLarge, color = SintoniaColors.TextSecondary)
            }
            if (movie.director.isNotBlank()) {
                Text("Direção: ${movie.director}", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextSecondary)
            }
            if (movie.cast.isNotBlank()) {
                Text("Elenco: ${movie.cast}", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextSecondary)
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showCollectionsDialog) {
        CollectionPickerDialog(
            collections = state.collections,
            selectedUuids = state.memberCollectionUuids,
            onToggle = { uuid -> viewModel.toggleInCollection(uuid, movie.streamId) },
            onCreate = { name -> viewModel.createCollectionAndAdd(name, movie.streamId) },
            onDismiss = { showCollectionsDialog = false }
        )
    }
}

@Composable
fun CollectionPickerDialog(
    collections: List<CollectionEntity>,
    selectedUuids: Set<String>,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Text("Salvar em coleções", style = MaterialTheme.typography.titleLarge, color = Color.White)
                collections.forEach { col ->
                    TvSelectableDialogRow(
                        label = col.name,
                        selected = col.uuid in selectedUuids,
                        onClick = { onToggle(col.uuid) }
                    )
                }
                SintoniaTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nova coleção") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("Fechar", color = SintoniaColors.TextSecondary) }
                    TvPrimaryButton(
                        label = "Criar e adicionar",
                        icon = Icons.Rounded.Add,
                        enabled = newName.isNotBlank(),
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreate(newName)
                                newName = ""
                            }
                        }
                    )
                }
            }
        }
    }
}
