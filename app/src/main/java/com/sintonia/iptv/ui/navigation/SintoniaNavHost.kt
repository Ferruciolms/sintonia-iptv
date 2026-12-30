package com.sintonia.iptv.ui.navigation

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.ProfileRepository
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.player.PlayerScreen
import com.sintonia.iptv.sync.ActiveSyncStatus
import com.sintonia.iptv.sync.EpgReminderAlert
import com.sintonia.iptv.sync.EpgReminderEventBus
import com.sintonia.iptv.sync.EpgReminderScheduler
import com.sintonia.iptv.sync.SyncScheduler
import com.sintonia.iptv.sync.lan.LanSyncManager
import com.sintonia.iptv.ui.components.LocalTvFocusMemory
import com.sintonia.iptv.ui.components.TvFocusMemory
import com.sintonia.iptv.ui.components.UpdateDialog
import com.sintonia.iptv.ui.epg.EpgGridScreen
import com.sintonia.iptv.ui.favorites.FavoritesScreen
import com.sintonia.iptv.ui.home.HomeScreen
import com.sintonia.iptv.ui.live.LiveScreen
import com.sintonia.iptv.ui.movies.MovieDetailScreen
import com.sintonia.iptv.ui.movies.MoviesScreen
import com.sintonia.iptv.ui.onboarding.OnboardingScreen
import com.sintonia.iptv.ui.profiles.ProfileManagerScreen
import com.sintonia.iptv.ui.profiles.ProfilePickerScreen
import com.sintonia.iptv.ui.search.SearchScreen
import com.sintonia.iptv.ui.series.SeriesDetailScreen
import com.sintonia.iptv.ui.series.SeriesScreen
import com.sintonia.iptv.ui.settings.CategoryManagerScreen
import com.sintonia.iptv.ui.settings.LanSyncScreen
import com.sintonia.iptv.ui.settings.SettingsScreen
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import com.sintonia.iptv.update.AppUpdateManager
import com.sintonia.iptv.update.AppUpdateUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val FOCUS_RESTORE_ATTEMPTS = 20
private const val FOCUS_RESTORE_EXACT_ATTEMPTS = 8
private const val FOCUS_RESTORE_STEP_MS = 50L

enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val showInPhoneBottomBar: Boolean
) {
    HOME("home", "Início", Icons.Rounded.Home, true),
    LIVE("live", "Ao vivo", Icons.Rounded.LiveTv, true),
    EPG("epg", "Guia", Icons.Rounded.CalendarMonth, true),
    MOVIES("movies", "Filmes", Icons.Rounded.Movie, true),
    SERIES("series", "Séries", Icons.Rounded.Tv, true),
    SEARCH("search", "Busca", Icons.Rounded.Search, false),
    FAVORITES("favorites", "Biblioteca", Icons.Rounded.Favorite, false),
    SETTINGS("settings", "Ajustes", Icons.Rounded.Settings, false)
}

object Routes {
    const val ONBOARDING = "onboarding?canCancel={canCancel}"
    const val PROFILE_PICKER = "profiles/picker"
    const val PROFILE_MANAGER = "profiles/manage"
    const val CATEGORY_MANAGER = "settings/categories"
    const val LAN_SYNC = "settings/lan_sync"
    const val MOVIE_DETAIL = "movie/{id}"
    const val SERIES_DETAIL = "series/{id}"
    const val PLAYER = "player/{type}/{id}?seriesId={seriesId}&catchupStart={catchupStart}&catchupDur={catchupDur}&catchupTitle={catchupTitle}"

    fun onboarding(canCancel: Boolean) = "onboarding?canCancel=$canCancel"
    fun movieDetail(id: Long) = "movie/$id"
    fun seriesDetail(id: Long) = "series/$id"
    fun playerLive(id: Long) = "player/${ContentType.LIVE}/$id"
    fun playerCatchup(id: Long, startMs: Long, durationMin: Int, title: String) =
        "player/${ContentType.LIVE}/$id?catchupStart=$startMs&catchupDur=$durationMin&catchupTitle=${Uri.encode(title)}"
    fun playerMovie(id: Long) = "player/${ContentType.MOVIE}/$id"
    fun playerEpisode(episodeId: Long, seriesId: Long) = "player/${ContentType.EPISODE}/$episodeId?seriesId=$seriesId"
}

sealed interface AppBootstrapState {
    data object Loading : AppBootstrapState
    data object NeedsOnboarding : AppBootstrapState
    data class Ready(
        val activeProviderId: Long,
        val autoLaunchChannelId: Long? = null,
        val activeProfileName: String = "Principal",
        val shouldShowProfilePicker: Boolean = false
    ) : AppBootstrapState
}

@HiltViewModel
class AppRootViewModel @Inject constructor(
    private val providerRepository: ProviderRepository,
    private val profileRepository: ProfileRepository,
    private val syncScheduler: SyncScheduler,
    private val lanSyncManager: LanSyncManager,
    private val appUpdateManager: AppUpdateManager,
    private val reminderScheduler: EpgReminderScheduler,
    private val reminderEventBus: EpgReminderEventBus,
    preferences: AppPreferences
) : ViewModel() {

    init {
        viewModelScope.launch {
            profileRepository.ensureDefaultProfile()
            lanSyncManager.ensureStartedIfEnabled()
            appUpdateManager.cleanupCachedApks()
            reminderScheduler.rescheduleAllPending()
        }
        // In-app fallback ticker so reminders fire promptly on Fire TV / Android TV even if AlarmManager is delayed
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(15_000L)
                if (reminderEventBus.isAppInForeground && reminderEventBus.activeAlert.value == null) {
                    val due = runCatching { reminderScheduler.getDuePendingReminders() }.getOrDefault(emptyList())
                    val next = due.firstOrNull()
                    if (next != null && reminderScheduler.markTriggered(next.id)) {
                        reminderEventBus.emit(
                            EpgReminderAlert(
                                reminderId = next.id,
                                channelId = next.channelStreamId,
                                channelName = next.channelName,
                                programTitle = next.programTitle,
                                startEpochMs = next.startEpochMs
                            )
                        )
                    }
                }
            }
        }
    }

    val bootstrap: StateFlow<AppBootstrapState> = combine(
        providerRepository.observeProviders(),
        profileRepository.observeProfiles(),
        preferences.settings
    ) { providers, profiles, settings ->
        if (providers.isEmpty()) {
            AppBootstrapState.NeedsOnboarding
        } else {
            val activeId = settings.activeProviderId
                ?.takeIf { id -> providers.any { it.id == id } }
                ?: providers.first().id
            val autoChannel = if (settings.launchLastChannel) settings.lastChannelId else null
            val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()
            AppBootstrapState.Ready(
                activeProviderId = activeId,
                autoLaunchChannelId = autoChannel,
                activeProfileName = activeProfile?.name ?: "Principal",
                shouldShowProfilePicker = profiles.size > 1 && settings.showProfilePickerOnLaunch
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppBootstrapState.Loading)

    val syncStatus: StateFlow<ActiveSyncStatus> = syncScheduler.observeGlobalSyncStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveSyncStatus())

    val updateState: StateFlow<AppUpdateUiState> = appUpdateManager.state
    val activeReminderAlert: StateFlow<EpgReminderAlert?> = reminderEventBus.activeAlert

    fun setAppForeground(inForeground: Boolean) {
        reminderEventBus.isAppInForeground = inForeground
    }

    suspend fun channelForReminder(reminderId: Long): Long? {
        val reminder = reminderScheduler.getTriggered(reminderId) ?: return null
        val provider = providerRepository.getProvider(reminder.providerId) ?: return null
        providerRepository.setActiveProvider(provider.id)
        return reminder.channelStreamId
    }

    fun dismissReminderAlert(reminderId: Long) {
        reminderEventBus.dismiss(reminderId)
    }

    fun onAppReady() {
        viewModelScope.launch {
            val active = providerRepository.getActiveProvider() ?: return@launch
            syncScheduler.syncOnLaunchIfStale(active.id)
        }
        appUpdateManager.checkForUpdates(manual = false)
    }

    fun triggerCatalogSync() {
        viewModelScope.launch {
            val active = providerRepository.getActiveProvider() ?: return@launch
            syncScheduler.enqueueImmediateSync(providerId = active.id, userInitiated = true)
        }
    }

    fun startAppUpdateDownload(info: com.sintonia.iptv.data.remote.update.AppUpdateInfo) {
        appUpdateManager.startDownload(info)
    }

    fun cancelAppUpdateDownload() {
        appUpdateManager.cancelDownload()
    }

    fun skipAppUpdate(tag: String) {
        appUpdateManager.skipVersion(tag)
    }

    fun dismissAppUpdateDialog() {
        appUpdateManager.dismissDialog()
    }

    fun recheckAppUpdatePermission() {
        appUpdateManager.recheckInstallPermission()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun SintoniaAppShell(
    widthSizeClass: WindowWidthSizeClass,
    pendingReminderId: Long?,
    onConsumedReminder: () -> Unit,
    rootViewModel: AppRootViewModel = hiltViewModel()
) {
    val bootstrap by rootViewModel.bootstrap.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val configuration = LocalConfiguration.current
    var consumedAutoLaunch by rememberSaveable { mutableStateOf(false) }

    when (bootstrap) {
        AppBootstrapState.Loading -> {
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
        else -> Unit
    }

    val startDest = when (val b = bootstrap) {
        is AppBootstrapState.NeedsOnboarding -> Routes.onboarding(canCancel = false)
        is AppBootstrapState.Ready -> if (b.shouldShowProfilePicker) Routes.PROFILE_PICKER else TopDestination.HOME.route
        else -> TopDestination.HOME.route
    }

    val navController = rememberNavController()
    val reminderScope = androidx.compose.runtime.rememberCoroutineScope()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route

    val readyProviderId = (bootstrap as? AppBootstrapState.Ready)?.activeProviderId
    LaunchedEffect(readyProviderId) {
        if (readyProviderId != null) {
            rootViewModel.onAppReady()
        }
    }

    LaunchedEffect(bootstrap) {
        val ready = bootstrap as? AppBootstrapState.Ready ?: return@LaunchedEffect
        if (!consumedAutoLaunch && pendingReminderId == null && ready.autoLaunchChannelId != null && ready.autoLaunchChannelId > 0L) {
            consumedAutoLaunch = true
            navController.navigate(Routes.playerLive(ready.autoLaunchChannelId))
        }
    }

    LaunchedEffect(pendingReminderId, bootstrap is AppBootstrapState.Ready) {
        if (pendingReminderId != null && pendingReminderId > 0L && bootstrap is AppBootstrapState.Ready) {
            consumedAutoLaunch = true
            rootViewModel.channelForReminder(pendingReminderId)?.let { id ->
                navController.navigate(Routes.playerLive(id))
            }
            onConsumedReminder()
        }
    }

    val isTopLevel = TopDestination.entries.any { it.route == currentRoute }
    val isPlayerRoute = currentRoute?.startsWith("player/") == true
    val isPhoneLandscape = !isTv && (
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            widthSizeClass != WindowWidthSizeClass.Compact
        )

    fun navigateTop(dest: TopDestination) {
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // TV sidebar + cursor state, declared before the NavHost so each destination can use it
    var sidebarExpanded by remember { mutableStateOf(false) }
    var focusContentNonce by remember { mutableIntStateOf(0) }
    // Stable FocusRequester per destination so changing `selected` NEVER mutates the modifier chain
    val railRequesters = remember { TopDestination.entries.associateWith { FocusRequester() } }
    val focusMemories = remember { mutableMapOf<String, TvFocusMemory>() }

    // Takes the route as a parameter: destinations must not capture `currentRoute`, or they would see a stale one
    fun focusSidebarActiveItem(route: String?) {
        val activeDest = TvSidebarDestinations.firstOrNull { it.route == route } ?: TopDestination.HOME
        runCatching { railRequesters.getValue(activeDest).requestFocus() }
    }

    /**
     * Wraps a top-level screen. On TV, Back opens the sidebar (screens register their own "back to
     * the top" handler after this one, so theirs runs first) and the cursor returns to where it was.
     */
    @Composable
    fun TopScreen(entry: NavBackStackEntry, content: @Composable () -> Unit) {
        if (!isTv) {
            content()
            return
        }
        val memory = remember(entry.id) { focusMemories.getOrPut(entry.id) { TvFocusMemory() } }
        BackHandler(enabled = !sidebarExpanded) { focusSidebarActiveItem(entry.destination.route) }
        CompositionLocalProvider(LocalTvFocusMemory provides memory) { content() }

        // Coming back from a detail page or the player: put the cursor where it was
        LaunchedEffect(memory) {
            if (!memory.hasHistory || sidebarExpanded) return@LaunchedEffect
            val before = memory.focusCount
            repeat(FOCUS_RESTORE_ATTEMPTS) { attempt ->
                delay(FOCUS_RESTORE_STEP_MS)
                if (memory.focusCount != before) return@LaunchedEffect
                if (memory.restore(newestOnly = attempt < FOCUS_RESTORE_EXACT_ATTEMPTS)) return@LaunchedEffect
            }
        }
    }

    @Composable
    fun AppNavHost(modifier: Modifier = Modifier) {
        NavHost(
            navController = navController,
            startDestination = startDest,
            enterTransition = { if (isTv) EnterTransition.None else fadeIn(tween(120)) },
            exitTransition = { if (isTv) ExitTransition.None else fadeOut(tween(100)) },
            popEnterTransition = { if (isTv) EnterTransition.None else fadeIn(tween(120)) },
            popExitTransition = { if (isTv) ExitTransition.None else fadeOut(tween(100)) },
            modifier = modifier
        ) {
            composable(
                route = Routes.ONBOARDING,
                arguments = listOf(navArgument("canCancel") { type = NavType.BoolType; defaultValue = false })
            ) { entry ->
                val canCancel = entry.arguments?.getBoolean("canCancel") ?: false
                OnboardingScreen(
                    canCancel = canCancel,
                    onCompleted = {
                        navController.navigate(TopDestination.HOME.route) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onCancel = { navController.popBackStack() }
                )
            }

            composable(TopDestination.HOME.route) { entry ->
                TopScreen(entry) {
                    HomeScreen(
                        onPlayLive = { navController.navigate(Routes.playerLive(it)) },
                        onPlayMovie = { navController.navigate(Routes.playerMovie(it)) },
                        onPlayEpisode = { epId, serId -> navController.navigate(Routes.playerEpisode(epId, serId)) },
                        onOpenMovieDetail = { navController.navigate(Routes.movieDetail(it)) },
                        onOpenSeriesDetail = { navController.navigate(Routes.seriesDetail(it)) }
                    )
                }
            }

            composable(TopDestination.LIVE.route) { entry ->
                TopScreen(entry) {
                    LiveScreen(
                        onPlayChannel = { navController.navigate(Routes.playerLive(it)) },
                        onPlayCatchup = { chId, startMs, durMin, title ->
                            navController.navigate(Routes.playerCatchup(chId, startMs, durMin, title))
                        }
                    )
                }
            }

            composable(TopDestination.EPG.route) { entry ->
                TopScreen(entry) {
                    EpgGridScreen(
                        onPlayLive = { navController.navigate(Routes.playerLive(it)) },
                        onPlayCatchup = { chId, startMs, durMin, title ->
                            navController.navigate(Routes.playerCatchup(chId, startMs, durMin, title))
                        }
                    )
                }
            }

            composable(TopDestination.MOVIES.route) { entry ->
                TopScreen(entry) {
                    MoviesScreen(onOpenMovie = { navController.navigate(Routes.movieDetail(it)) })
                }
            }

            composable(
                route = Routes.MOVIE_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                MovieDetailScreen(
                    movieId = id,
                    onBack = { navController.popBackStack() },
                    onPlayMovie = { navController.navigate(Routes.playerMovie(it)) }
                )
            }

            composable(TopDestination.SERIES.route) { entry ->
                TopScreen(entry) {
                    SeriesScreen(onOpenSeries = { navController.navigate(Routes.seriesDetail(it)) })
                }
            }

            composable(
                route = Routes.SERIES_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                SeriesDetailScreen(
                    seriesId = id,
                    onBack = { navController.popBackStack() },
                    onPlayEpisode = { epId, serId -> navController.navigate(Routes.playerEpisode(epId, serId)) }
                )
            }

            composable(TopDestination.SEARCH.route) { entry ->
                TopScreen(entry) {
                    SearchScreen(
                        onPlayLive = { navController.navigate(Routes.playerLive(it)) },
                        onOpenMovie = { navController.navigate(Routes.movieDetail(it)) },
                        onOpenSeries = { navController.navigate(Routes.seriesDetail(it)) }
                    )
                }
            }

            composable(TopDestination.FAVORITES.route) { entry ->
                TopScreen(entry) {
                    FavoritesScreen(
                        onPlayLive = { navController.navigate(Routes.playerLive(it)) },
                        onOpenMovie = { navController.navigate(Routes.movieDetail(it)) },
                        onOpenSeries = { navController.navigate(Routes.seriesDetail(it)) }
                    )
                }
            }

            composable(Routes.PROFILE_PICKER) {
                ProfilePickerScreen(
                    onProfileSelected = {
                        navController.navigate(TopDestination.HOME.route) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onManageProfiles = { navController.navigate(Routes.PROFILE_MANAGER) }
                )
            }

            composable(Routes.PROFILE_MANAGER) {
                ProfileManagerScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.CATEGORY_MANAGER) {
                CategoryManagerScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.LAN_SYNC) {
                LanSyncScreen(onBack = { navController.popBackStack() })
            }

            composable(TopDestination.SETTINGS.route) { entry ->
                TopScreen(entry) {
                    SettingsScreen(
                        onAddProvider = { navController.navigate(Routes.onboarding(canCancel = true)) },
                        onManageProfiles = { navController.navigate(Routes.PROFILE_MANAGER) },
                        onManageCategories = { navController.navigate(Routes.CATEGORY_MANAGER) },
                        onOpenLanSync = { navController.navigate(Routes.LAN_SYNC) }
                    )
                }
            }

            composable(
                route = Routes.PLAYER,
                arguments = listOf(
                    navArgument("type") { type = NavType.StringType },
                    navArgument("id") { type = NavType.LongType },
                    navArgument("seriesId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("catchupStart") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("catchupDur") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("catchupTitle") { type = NavType.StringType; defaultValue = "" }
                )
            ) { entry ->
                val args = entry.arguments!!
                PlayerScreen(
                    contentType = args.getString("type").orEmpty(),
                    contentId = args.getLong("id"),
                    parentSeriesId = args.getLong("seriesId"),
                    catchupStartMs = args.getLong("catchupStart"),
                    catchupDurationMin = args.getInt("catchupDur"),
                    catchupTitle = args.getString("catchupTitle").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    // TV keeps the NavHost at one place for every route: moving it would rebuild it and lose the
    // scroll position and cursor of the screen you came from.
    if (isTv) {
        val focusManager = LocalFocusManager.current
        val contentFocusRequester = remember { FocusRequester() }

        fun dismissSidebarToContent() {
            focusContentNonce++
        }

        LaunchedEffect(focusContentNonce) {
            if (focusContentNonce == 0) return@LaunchedEffect
            // Never clear focus here: if the screen is not ready, the cursor stays visible in the sidebar
            repeat(FOCUS_RESTORE_ATTEMPTS) { attempt ->
                delay(FOCUS_RESTORE_STEP_MS)
                val memory = navController.currentBackStackEntry?.id?.let { focusMemories[it] }
                val exact = attempt < FOCUS_RESTORE_EXACT_ATTEMPTS
                val restored = memory?.restore(newestOnly = exact) == true
                if (!restored && (memory?.hasHistory != true || !exact)) {
                    runCatching { contentFocusRequester.requestFocus() }
                }
                if (!sidebarExpanded) return@LaunchedEffect
            }
        }

        LaunchedEffect(isTopLevel) {
            if (!isTopLevel) sidebarExpanded = false
        }

        // Fixed-width AppNavHost alongside a minimized floating icon dock that expands over content:
        // Expanding/collapsing NEVER resizes or re-lays out AppNavHost on TV sticks!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Menu && isTopLevel) {
                        if (sidebarExpanded) dismissSidebarToContent() else focusSidebarActiveItem(currentRoute)
                        true
                    } else {
                        false
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = if (isTopLevel) TV_CONTENT_START_PADDING else 0.dp)
                    .focusRequester(contentFocusRequester)
                    .focusGroup()
            ) {
                AppNavHost(modifier = Modifier.fillMaxSize())
            }

            if (isTopLevel) {
                // Subtle non-layout-shifting floating sync status overlay (bottom-end avoids all top headers/controls)
                SyncStatusFloatingOverlay(
                    syncStatusFlow = rootViewModel.syncStatus,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 18.dp, end = 24.dp)
                )

                val activeProfileName = (bootstrap as? AppBootstrapState.Ready)?.activeProfileName ?: "Principal"
                TvFloatingSidebarOverlay(
                    expanded = sidebarExpanded,
                    currentRoute = currentRoute,
                    activeProfileName = activeProfileName,
                    syncStatusFlow = rootViewModel.syncStatus,
                    itemRequesters = railRequesters,
                    onExpandedChanged = { hasFocus ->
                        sidebarExpanded = hasFocus
                    },
                    onSelectDestination = { dest ->
                        if (currentRoute != dest.route) {
                            navigateTop(dest)
                        }
                        dismissSidebarToContent()
                    },
                    onOpenProfiles = {
                        focusManager.clearFocus(force = true)
                        sidebarExpanded = false
                        navController.navigate(Routes.PROFILE_PICKER)
                    },
                    onTriggerSync = rootViewModel::triggerCatalogSync,
                    onDismiss = ::dismissSidebarToContent
                )
            }
        }
    } else if (!isTopLevel) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
                .then(
                    if (!isPlayerRoute) Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    else Modifier
                )
        ) {
            AppNavHost(modifier = Modifier.fillMaxSize())
        }
    } else if (isPhoneLandscape) {
        // Dedicated Phone Landscape shell: pure OLED background edge-to-edge, interactive UI padded inside
        // safeDrawing insets (camera cutout, status bar & navigation bar) with a compact scrollable touch rail.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SintoniaColors.Background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                PhoneLandscapeTouchRail(
                    currentRoute = currentRoute,
                    syncStatusFlow = rootViewModel.syncStatus,
                    onOpenProfiles = { navController.navigate(Routes.PROFILE_PICKER) },
                    onSelectDestination = ::navigateTop,
                    onTriggerSync = rootViewModel::triggerCatalogSync
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    AppNavHost(modifier = Modifier.fillMaxSize())
                    SyncStatusFloatingOverlay(
                        syncStatusFlow = rootViewModel.syncStatus,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 10.dp, end = 14.dp)
                    )
                }
            }
        }
    } else {
        Scaffold(
            containerColor = SintoniaColors.Background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Sintonia",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = SintoniaColors.Background),
                    actions = {
                        IsolatedPhoneSyncActionButton(
                            syncStatusFlow = rootViewModel.syncStatus,
                            onTriggerSync = rootViewModel::triggerCatalogSync
                        )
                        IconButton(onClick = { navigateTop(TopDestination.SEARCH) }) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Busca",
                                tint = if (currentRoute == TopDestination.SEARCH.route) Color.White else SintoniaColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { navigateTop(TopDestination.FAVORITES) }) {
                            Icon(
                                Icons.Rounded.Favorite,
                                contentDescription = "Biblioteca",
                                tint = if (currentRoute == TopDestination.FAVORITES.route) Color.White else SintoniaColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { navController.navigate(Routes.PROFILE_PICKER) }) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = "Perfil",
                                tint = SintoniaColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { navigateTop(TopDestination.SETTINGS) }) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "Ajustes",
                                tint = if (currentRoute == TopDestination.SETTINGS.route) Color.White else SintoniaColors.TextSecondary
                            )
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = SintoniaColors.Surface) {
                    TopDestination.entries.filter { it.showInPhoneBottomBar }.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTop(dest) },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.Black,
                                selectedTextColor = Color.White,
                                indicatorColor = Color.White,
                                unselectedIconColor = SintoniaColors.TextSecondary,
                                unselectedTextColor = SintoniaColors.TextMuted
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AppNavHost(modifier = Modifier.fillMaxSize())
                SyncStatusFloatingOverlay(
                    syncStatusFlow = rootViewModel.syncStatus,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )
            }
        }
    }

    val isOnboardingRoute = currentRoute?.startsWith("onboarding") == true
    if (!isPlayerRoute && !isOnboardingRoute) {
        AppUpdateDialogHost(
            updateStateFlow = rootViewModel.updateState,
            onStartDownload = rootViewModel::startAppUpdateDownload,
            onCancelDownload = rootViewModel::cancelAppUpdateDownload,
            onSkipVersion = rootViewModel::skipAppUpdate,
            onDismiss = rootViewModel::dismissAppUpdateDialog,
            onRecheckPermission = rootViewModel::recheckAppUpdatePermission
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> rootViewModel.setAppForeground(true)
                Lifecycle.Event.ON_PAUSE -> rootViewModel.setAppForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            rootViewModel.setAppForeground(false)
        }
    }

    EpgReminderBannerHost(
        alertFlow = rootViewModel.activeReminderAlert,
        onWatchChannel = { alert ->
            rootViewModel.dismissReminderAlert(alert.reminderId)
            reminderScope.launch {
                rootViewModel.channelForReminder(alert.reminderId)?.let { id ->
                    navController.navigate(Routes.playerLive(id))
                }
            }
        },
        onDismiss = { alert ->
            rootViewModel.dismissReminderAlert(alert.reminderId)
        }
    )
}

@Composable
private fun EpgReminderBannerHost(
    alertFlow: StateFlow<EpgReminderAlert?>,
    onWatchChannel: (EpgReminderAlert) -> Unit,
    onDismiss: (EpgReminderAlert) -> Unit
) {
    val alert by alertFlow.collectAsStateWithLifecycle()
    val current = alert ?: return
    val isTv = LocalIsTv.current
    val watchFocusRequester = remember(current.reminderId) { FocusRequester() }

    LaunchedEffect(current.reminderId) {
        if (isTv) {
            kotlinx.coroutines.delay(60L)
            runCatching { watchFocusRequester.requestFocus() }
        }
        kotlinx.coroutines.delay(30_000L)
        onDismiss(current)
    }

    // Pressing Back on TV/mobile dismisses the floating reminder banner cleanly
    BackHandler(enabled = true) {
        onDismiss(current)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = if (isTv) Alignment.TopEnd else Alignment.TopCenter
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF5121216),
            border = BorderStroke(1.dp, SintoniaColors.Border),
            shadowElevation = 12.dp,
            modifier = (if (isTv) Modifier.width(340.dp) else Modifier.fillMaxWidth())
                .focusGroup()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Começa em breve",
                        style = MaterialTheme.typography.labelLarge,
                        color = SintoniaColors.TextSecondary
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = current.programTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = current.channelName,
                        style = MaterialTheme.typography.bodySmall,
                        color = SintoniaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.sintonia.iptv.ui.components.TvPrimaryButton(
                        label = "Assistir",
                        onClick = { onWatchChannel(current) },
                        modifier = Modifier.focusRequester(watchFocusRequester)
                    )
                    com.sintonia.iptv.ui.components.TvSecondaryButton(
                        label = "Dispensar",
                        onClick = { onDismiss(current) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUpdateDialogHost(
    updateStateFlow: StateFlow<AppUpdateUiState>,
    onStartDownload: (com.sintonia.iptv.data.remote.update.AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit,
    onRecheckPermission: () -> Unit
) {
    val updateState by updateStateFlow.collectAsStateWithLifecycle()
    UpdateDialog(
        state = updateState,
        onStartDownload = onStartDownload,
        onCancelDownload = onCancelDownload,
        onSkipVersion = onSkipVersion,
        onDismiss = onDismiss,
        onRecheckPermission = onRecheckPermission
    )
}

/**
 * Isolated, non-layout-shifting floating sync pill.
 * Collecting syncStatus inside this leaf composable ensures progress updates NEVER recompose AppNavHost
 * and never shift the screen layout up/down during catalog sync.
 */
@Composable
private fun SyncStatusFloatingOverlay(
    syncStatusFlow: StateFlow<ActiveSyncStatus>,
    modifier: Modifier = Modifier
) {
    val syncStatus by syncStatusFlow.collectAsStateWithLifecycle()
    if (!syncStatus.isRunning) return

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xEB0E1118),
        border = BorderStroke(1.dp, SintoniaColors.Secondary.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .width(260.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = SintoniaColors.Secondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (syncStatus.percent > 0) {
                        "${syncStatus.stage} (${syncStatus.percent}%)"
                    } else {
                        syncStatus.stage
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (syncStatus.percent > 0) {
                LinearProgressIndicator(
                    progress = { (syncStatus.percent / 100f).coerceIn(0f, 1f) },
                    color = SintoniaColors.Secondary,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            } else {
                LinearProgressIndicator(
                    color = SintoniaColors.Secondary,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

@Composable
private fun IsolatedPhoneSyncActionButton(
    syncStatusFlow: StateFlow<ActiveSyncStatus>,
    onTriggerSync: () -> Unit
) {
    val syncStatus by syncStatusFlow.collectAsStateWithLifecycle()
    IconButton(
        onClick = onTriggerSync,
        enabled = !syncStatus.isRunning
    ) {
        Icon(
            Icons.Rounded.Sync,
            contentDescription = "Atualizar catálogo",
            tint = if (syncStatus.isRunning) SintoniaColors.Secondary else SintoniaColors.TextSecondary
        )
    }
}

@Composable
private fun PhoneLandscapeTouchRail(
    currentRoute: String?,
    syncStatusFlow: StateFlow<ActiveSyncStatus>,
    onOpenProfiles: () -> Unit,
    onSelectDestination: (TopDestination) -> Unit,
    onTriggerSync: () -> Unit
) {
    val syncStatus by syncStatusFlow.collectAsStateWithLifecycle()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxHeight()
            .width(56.dp)
            .background(Color(0xFF07070A))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 8.dp)
    ) {
        PhoneRailIconButton(
            icon = Icons.Rounded.Person,
            contentDescription = "Perfis",
            selected = false,
            onClick = onOpenProfiles
        )
        TopDestination.entries.forEach { dest ->
            PhoneRailIconButton(
                icon = dest.icon,
                contentDescription = dest.label,
                selected = currentRoute == dest.route,
                onClick = { onSelectDestination(dest) }
            )
        }
        PhoneRailIconButton(
            icon = Icons.Rounded.Sync,
            contentDescription = "Atualizar catálogo",
            selected = syncStatus.isRunning,
            tintOverride = if (syncStatus.isRunning) SintoniaColors.Secondary else null,
            onClick = { if (!syncStatus.isRunning) onTriggerSync() }
        )
    }
}

@Composable
private fun PhoneRailIconButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    tintOverride: Color? = null
) {
    val bg = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent
    val fg = tintOverride ?: if (selected) Color.White else SintoniaColors.TextSecondary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bg)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(21.dp)
        )
    }
}
