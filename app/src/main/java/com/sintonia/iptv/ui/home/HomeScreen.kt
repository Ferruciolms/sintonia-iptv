package com.sintonia.iptv.ui.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity
import com.sintonia.iptv.data.local.WatchlistEntity
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.CatalogRepository
import com.sintonia.iptv.data.repository.EpgRepository
import com.sintonia.iptv.data.repository.LibraryRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.domain.catalog.displayTitle
import com.sintonia.iptv.domain.recommendation.HomeFeed
import com.sintonia.iptv.domain.recommendation.RecommendationEngine
import com.sintonia.iptv.domain.recommendation.RecommendationItem
import com.sintonia.iptv.domain.recommendation.RecommendationRow
import com.sintonia.iptv.sync.ActiveSyncStatus
import com.sintonia.iptv.sync.CatalogSyncCoordinator
import com.sintonia.iptv.sync.SyncScheduler
import com.sintonia.iptv.sync.gateDuringSync
import com.sintonia.iptv.ui.components.HistoryItemOptionsDialog
import com.sintonia.iptv.ui.components.LandscapeMediaCard
import com.sintonia.iptv.ui.components.PosterCard
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.LocalLowPerfDevice
import com.sintonia.iptv.ui.theme.SintoniaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class HomeUiState(
    val providerName: String = "",
    val feed: HomeFeed = HomeFeed(null, emptyList()),
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val catalogRepository: CatalogRepository,
    private val epgRepository: EpgRepository,
    private val userStateRepository: UserStateRepository,
    private val libraryRepository: LibraryRepository,
    private val preferences: AppPreferences,
    private val syncCoordinator: CatalogSyncCoordinator
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = preferences.settings
        .flatMapLatest { settings ->
            val provider = providerRepository.getActiveProvider()
            if (provider == null) {
                flowOf(HomeUiState(isLoading = false))
            } else {
                val profileId = settings.activeProfileId
                // Bounded, TV-stick-safe flows gated during catalog sync so Home never flickers
                val boundedCatalog = combine(
                    catalogRepository.observeChannelsLimited(provider.id, limit = 60),
                    catalogRepository.observeRecentMovies(provider.id, limit = 60),
                    catalogRepository.observeRecentSeries(provider.id, limit = 60)
                ) { ch, mov, ser -> Triple(ch, mov, ser) }
                    .gateDuringSync(syncCoordinator.isCatalogSyncing)
                    .debounce(200L)
                    .distinctUntilChanged()

                val userFlow = combine(
                    userStateRepository.observeHistory(provider.id, profileId),
                    userStateRepository.observeFavorites(provider.id, profileId),
                    libraryRepository.observeWatchlist(provider.id, profileId),
                    epgRepository.observeCurrentProgramsMap(
                        providerId = provider.id,
                        nowEpochMs = System.currentTimeMillis(),
                        epgOffsetHours = settings.epgOffsetHours
                    )
                        .gateDuringSync(syncCoordinator.isEpgSyncing)
                        .debounce(200L)
                        .distinctUntilChanged()
                ) { hist, favs, watch, progs -> UserHomeData(hist, favs, watch, progs) }

                combine(boundedCatalog, userFlow) { (recentCh, recentMov, recentSer), user ->
                    HomeQueryInput(provider.id, provider.name, recentCh, recentMov, recentSer, user)
                }.mapLatest { input ->
                    val pid = input.providerId
                    val user = input.user

                    // Fetch exact referenced items (history, favorites, watchlist) + top taste categories
                    val neededChannelIds = buildList {
                        user.history.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                        user.favorites.filter { it.contentType == ContentType.LIVE }.forEach { add(it.contentId) }
                    }
                    val neededMovieIds = buildList {
                        user.history.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                        user.favorites.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                        user.watchlist.filter { it.contentType == ContentType.MOVIE }.forEach { add(it.contentId) }
                    }
                    val neededSeriesIds = buildList {
                        user.history.filter { it.contentType == ContentType.EPISODE && it.parentSeriesId != 0L }
                            .forEach { add(it.parentSeriesId) }
                        user.favorites.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                        user.watchlist.filter { it.contentType == ContentType.SERIES }.forEach { add(it.contentId) }
                    }
                    val topCats = user.history
                        .filter { it.categoryId.isNotBlank() && it.totalWatchMs > 0L }
                        .groupBy { it.categoryId }
                        .entries
                        .sortedByDescending { entry -> entry.value.sumOf { it.totalWatchMs } }
                        .take(3)
                        .map { it.key }

                    val channels = (input.recentChannels + catalogRepository.getChannelsByIds(pid, neededChannelIds))
                        .distinctBy { it.streamId }
                    val movies = (
                        input.recentMovies +
                            catalogRepository.getMoviesByIds(pid, neededMovieIds) +
                            catalogRepository.getTopRatedMoviesInCategories(pid, topCats, limit = 40)
                        ).distinctBy { it.streamId }
                    val series = (
                        input.recentSeries +
                            catalogRepository.getSeriesByIds(pid, neededSeriesIds) +
                            catalogRepository.getTopRatedSeriesInCategories(pid, topCats, limit = 40)
                        ).distinctBy { it.seriesId }

                    val baseFeed = RecommendationEngine.buildFeed(
                        channels = channels,
                        movies = movies,
                        series = series,
                        history = user.history,
                        favorites = user.favorites,
                        currentPrograms = user.programs
                    )

                    val movById = movies.associateBy { it.streamId }
                    val serById = series.associateBy { it.seriesId }
                    val watchlistItems = user.watchlist.mapNotNull { w ->
                        when (w.contentType) {
                            ContentType.MOVIE -> movById[w.contentId]?.let { m ->
                                RecommendationItem(
                                    contentType = ContentType.MOVIE,
                                    contentId = m.streamId,
                                    title = m.displayTitle(),
                                    subtitle = m.genre,
                                    imageUrl = m.posterUrl,
                                    backdropUrl = m.backdropUrl.ifBlank { m.posterUrl },
                                    rating = m.rating
                                )
                            }
                            ContentType.SERIES -> serById[w.contentId]?.let { s ->
                                RecommendationItem(
                                    contentType = ContentType.SERIES,
                                    contentId = s.seriesId,
                                    title = s.displayTitle(),
                                    subtitle = s.genre,
                                    imageUrl = s.posterUrl,
                                    backdropUrl = s.backdropUrl.ifBlank { s.posterUrl },
                                    rating = s.rating
                                )
                            }
                            else -> null
                        }
                    }

                    val finalRows = if (watchlistItems.isNotEmpty()) {
                        val rows = baseFeed.rows.toMutableList()
                        val insertIdx = if (rows.firstOrNull()?.id == "continue_watching") 1 else 0
                        rows.add(insertIdx, RecommendationRow("my_watchlist", "Minha Lista", watchlistItems))
                        rows
                    } else baseFeed.rows

                    HomeUiState(
                        providerName = input.providerName,
                        feed = baseFeed.copy(rows = finalRows),
                        isLoading = false
                    )
                }.flowOn(Dispatchers.Default)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun removeFromHistory(item: RecommendationItem) {
        viewModelScope.launch {
            val provider = providerRepository.getActiveProvider() ?: return@launch
            val profileId = preferences.settings.first().activeProfileId
            when (item.contentType) {
                ContentType.SERIES -> userStateRepository.removeSeriesFromHistory(provider.id, item.contentId, profileId)
                else -> userStateRepository.removeHistoryItem(provider.id, item.contentType, item.contentId, profileId)
            }
        }
    }

    private data class UserHomeData(
        val history: List<WatchHistoryEntity>,
        val favorites: List<FavoriteEntity>,
        val watchlist: List<WatchlistEntity>,
        val programs: Map<String, ProgramEntity>
    )

    private data class HomeQueryInput(
        val providerId: Long,
        val providerName: String,
        val recentChannels: List<com.sintonia.iptv.data.local.ChannelEntity>,
        val recentMovies: List<com.sintonia.iptv.data.local.MovieEntity>,
        val recentSeries: List<com.sintonia.iptv.data.local.SeriesEntity>,
        val user: UserHomeData
    )
}

@Composable
fun HomeScreen(
    onPlayLive: (Long) -> Unit,
    onPlayMovie: (Long) -> Unit,
    onPlayEpisode: (episodeId: Long, seriesId: Long) -> Unit,
    onOpenMovieDetail: (Long) -> Unit,
    onOpenSeriesDetail: (Long) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val lowPerf = LocalLowPerfDevice.current
    val isPhoneLandscape = !isTv && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var historyOptionsItem by remember { mutableStateOf<RecommendationItem?>(null) }
    // Isolated MutableStateFlow: focusing a card NEVER recomposes the Home rows LazyColumn!
    val focusedHeroFlow = remember { MutableStateFlow<RecommendationItem?>(null) }

    fun handleItemClick(item: RecommendationItem) {
        when (item.contentType) {
            ContentType.LIVE -> onPlayLive(item.contentId)
            ContentType.MOVIE -> onOpenMovieDetail(item.contentId)
            ContentType.SERIES -> onOpenSeriesDetail(item.contentId)
            ContentType.EPISODE -> onPlayEpisode(item.contentId, item.parentSeriesId)
        }
    }

    // "Detalhes" must not start playback: the details of an episode are its series page
    fun handleDetails(item: RecommendationItem) {
        if (item.contentType == ContentType.EPISODE && item.parentSeriesId != 0L) {
            onOpenSeriesDetail(item.parentSeriesId)
        } else {
            handleItemClick(item)
        }
    }

    fun handleDirectPlay(item: RecommendationItem) {
        when (item.contentType) {
            ContentType.LIVE -> onPlayLive(item.contentId)
            ContentType.MOVIE -> onPlayMovie(item.contentId)
            ContentType.SERIES -> onOpenSeriesDetail(item.contentId)
            ContentType.EPISODE -> onPlayEpisode(item.contentId, item.parentSeriesId)
        }
    }

    if (state.isLoading) {
        Box(
            Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    // TV: first Back returns the cursor to the hero, the next one opens the sidebar
    val heroPlayFocus = remember { FocusRequester() }
    var rowsHaveFocus by remember { mutableStateOf(false) }
    // A focused row card has already filled the hero, so its button is there to receive the cursor
    BackHandler(enabled = isTv && rowsHaveFocus) {
        runCatching { heroPlayFocus.requestFocus() }
    }

    if (isTv) {
        // Apple TV+ fixed Hero at top + independently scrolling rows below (focused hero is ALWAYS visible)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            IsolatedTvHeroSection(
                defaultHero = state.feed.hero,
                focusedHeroFlow = focusedHeroFlow,
                providerName = state.providerName,
                lowPerf = lowPerf,
                onPlay = ::handleDirectPlay,
                onDetails = ::handleDetails,
                playFocusRequester = heroPlayFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    // Leaves room for one whole poster row below on a 540 dp tall screen
                    .height(240.dp)
            )
            if (state.feed.rows.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Nenhum conteúdo sincronizado ainda. Use o botão Atualizar na barra lateral.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = SintoniaColors.TextSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { rowsHaveFocus = it.hasFocus }
                        .focusGroup(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(state.feed.rows, key = { it.id }) { row ->
                        val isHistoryRow = row.id == "continue_watching" || row.id == "your_channels"
                        HomeMediaRow(
                            row = row,
                            isTv = true,
                            onItemClick = { item ->
                                if (row.id == "continue_watching") handleDirectPlay(item)
                                else handleItemClick(item)
                            },
                            onItemFocused = { item -> focusedHeroFlow.value = item },
                            onItemLongClick = if (isHistoryRow) { item -> historyOptionsItem = item } else null
                        )
                    }
                }
            }
        }
    } else {
        val activeHero = state.feed.hero
        // Mobile scrollable layout (compact hero in landscape so first row is visible immediately)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(if (isPhoneLandscape) 16.dp else 24.dp)
        ) {
            if (activeHero != null) {
                item(key = "hero") {
                    FullBleedHeroBanner(
                        item = activeHero,
                        providerName = state.providerName,
                        isTv = false,
                        lowPerf = lowPerf,
                        onPlay = { handleDirectPlay(activeHero) },
                        onDetails = { handleDetails(activeHero) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isPhoneLandscape) 192.dp else 310.dp)
                    )
                }
            }
            if (state.feed.rows.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Nenhum conteúdo sincronizado ainda. Toque no botão Atualizar no menu.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = SintoniaColors.TextSecondary
                        )
                    }
                }
            } else {
                items(state.feed.rows, key = { it.id }) { row ->
                    val isHistoryRow = row.id == "continue_watching" || row.id == "your_channels"
                    HomeMediaRow(
                        row = row,
                        isTv = false,
                        onItemClick = { item ->
                            if (row.id == "continue_watching") handleDirectPlay(item)
                            else handleItemClick(item)
                        },
                        onItemFocused = null,
                        onItemLongClick = if (isHistoryRow) { item -> historyOptionsItem = item } else null
                    )
                }
            }
        }
    }

    historyOptionsItem?.let { item ->
        HistoryItemOptionsDialog(
            title = item.title,
            onOpen = { handleItemClick(item) },
            onRemove = { viewModel.removeFromHistory(item) },
            onDismiss = { historyOptionsItem = null }
        )
    }
}

@Composable
private fun IsolatedTvHeroSection(
    defaultHero: RecommendationItem?,
    focusedHeroFlow: StateFlow<RecommendationItem?>,
    providerName: String,
    lowPerf: Boolean,
    onPlay: (RecommendationItem) -> Unit,
    onDetails: (RecommendationItem) -> Unit,
    playFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val focused by focusedHeroFlow.collectAsStateWithLifecycle()
    val rawActive = focused ?: defaultHero ?: return
    // Debounce hero backdrop swap slightly during rapid TV D-pad scrolling so we don't decode 15 throwaway images
    var displayedHero by remember(defaultHero) { mutableStateOf(rawActive) }
    LaunchedEffect(rawActive) {
        if (displayedHero.contentType == rawActive.contentType && displayedHero.contentId == rawActive.contentId) {
            displayedHero = rawActive
            return@LaunchedEffect
        }
        delay(if (lowPerf) 200L else 90L)
        displayedHero = rawActive
    }
    FullBleedHeroBanner(
        item = displayedHero,
        providerName = providerName,
        isTv = true,
        lowPerf = lowPerf,
        onPlay = { onPlay(displayedHero) },
        onDetails = { onDetails(displayedHero) },
        playModifier = Modifier.focusRequester(playFocusRequester),
        modifier = modifier
    )
}

@Composable
private fun HomeMediaRow(
    row: RecommendationRow,
    isTv: Boolean,
    onItemClick: (RecommendationItem) -> Unit,
    onItemFocused: ((RecommendationItem) -> Unit)?,
    onItemLongClick: ((RecommendationItem) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleLarge,
            color = SintoniaColors.TextPrimary,
            modifier = Modifier.padding(horizontal = if (isTv) 28.dp else 18.dp)
        )
        LazyRow(
            // Extra vertical padding ensures scaled focused cards never clip top/bottom borders
            contentPadding = PaddingValues(horizontal = if (isTv) 28.dp else 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(row.items, key = { "${row.id}_${it.contentType}_${it.contentId}" }) { item ->
                if (row.isLandscape) {
                    LandscapeMediaCard(
                        title = item.title,
                        subtitle = item.subtitle,
                        imageUrl = item.imageUrl,
                        isLive = item.isLive,
                        progressFraction = item.progressFraction,
                        onClick = { onItemClick(item) },
                        onFocused = onItemFocused?.let { cb -> { cb(item) } },
                        onLongClick = onItemLongClick?.let { cb -> { cb(item) } }
                    )
                } else {
                    PosterCard(
                        width = if (isTv) 112.dp else 152.dp,
                        title = item.title,
                        subtitle = item.subtitle,
                        posterUrl = item.imageUrl,
                        rating = item.rating,
                        progressFraction = item.progressFraction,
                        onClick = { onItemClick(item) },
                        onFocused = onItemFocused?.let { cb -> { cb(item) } },
                        onLongClick = onItemLongClick?.let { cb -> { cb(item) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun FullBleedHeroBanner(
    item: RecommendationItem,
    providerName: String,
    isTv: Boolean,
    lowPerf: Boolean,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    playModifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bgUrl = item.backdropUrl.ifBlank { item.imageUrl }

    Box(
        modifier = modifier.background(SintoniaColors.Background)
    ) {
        if (lowPerf) {
            // Instant swap on Fire Stick to avoid decoding 2 full backdrops simultaneously
            if (bgUrl.isNotBlank()) {
                val req = remember(bgUrl) { SintoniaImages.hero(context, bgUrl) }
                AsyncImage(
                    model = req,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Crossfade(
                targetState = bgUrl,
                animationSpec = tween(320),
                label = "hero_backdrop"
            ) { url ->
                if (url.isNotBlank()) {
                    val req = remember(url) { SintoniaImages.hero(context, url) }
                    AsyncImage(
                        model = req,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(SintoniaColors.SurfaceElevated))
                }
            }
        }

        // Single cached scrim pass instead of 2 full-screen Brush Box layers on every recomposition
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val horiz = Brush.horizontalGradient(
                        0f to Color(0xF5000000),
                        0.55f to Color(0xA6000000),
                        1f to Color(0x1A000000)
                    )
                    val vert = Brush.verticalGradient(
                        0f to Color(0x44000000),
                        0.45f to Color.Transparent,
                        0.82f to Color(0xCC000000),
                        1f to Color(0xFF000000)
                    )
                    onDrawBehind {
                        drawRect(horiz)
                        drawRect(vert)
                    }
                }
        )

        Column(
            verticalArrangement = Arrangement.Bottom,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isTv) 28.dp else 18.dp, vertical = 20.dp)
        ) {
            if (providerName.isNotBlank()) {
                Text(
                    text = providerName.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = SintoniaColors.TextSecondary
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(if (isTv) 0.68f else 1f)
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SintoniaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(if (isTv) 0.62f else 1f)
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvPrimaryButton(
                    label = "Assistir agora",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onPlay,
                    modifier = playModifier
                )
                if (!item.isLive) {
                    TvSecondaryButton(
                        label = "Detalhes",
                        icon = Icons.Rounded.Info,
                        onClick = onDetails
                    )
                }
            }
        }
    }
}
