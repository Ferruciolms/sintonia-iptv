package com.sintonia.iptv.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.TvSelectableDialogRow
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private enum class GestureHudKind { BRIGHTNESS, VOLUME, SEEK }

private enum class ControlsInitialFocusTarget { FIRST_MENU_ITEM, PLAY_PAUSE }

private data class GestureHudState(
    val kind: GestureHudKind,
    val label: String,
    val fraction: Float? = null,
    val nonce: Long = 0L
)

private data class PlaybackProgressSnapshot(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/** The decoder can fail before Media3 exposes a video format, even while audio is playing. */
@Composable
internal fun FirstFrameWatchdog(
    playbackState: Int,
    hasLiveAlternatives: Boolean,
    videoFormat: () -> Format?,
    onTimeout: (Int, Int, String?) -> Unit
) {
    val latestTimeout by rememberUpdatedState(onTimeout)
    val latestFormat by rememberUpdatedState(videoFormat)
    LaunchedEffect(playbackState, hasLiveAlternatives) {
        when (playbackState) {
            Player.STATE_READY -> delay(StreamResiliencePolicy.FIRST_FRAME_TIMEOUT_MS)
            Player.STATE_BUFFERING -> {
                if (!hasLiveAlternatives) return@LaunchedEffect
                delay(StreamResiliencePolicy.LIVE_STARTUP_TIMEOUT_MS)
            }
            else -> return@LaunchedEffect
        }
        val format = latestFormat()
        latestTimeout(format?.width ?: 0, format?.height ?: 0, format?.sampleMimeType)
    }
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    contentType: String,
    contentId: Long,
    parentSeriesId: Long = 0L,
    catchupStartMs: Long = 0L,
    catchupDurationMin: Int = 0,
    catchupTitle: String = "",
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isTv = LocalIsTv.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    var controlsVisible by remember { mutableStateOf(!isTv) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showTrackDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showVariantDialog by remember { mutableStateOf(false) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var showLockHint by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var showChannelZapOsd by remember { mutableStateOf(false) }
    var channelZapNonce by remember { mutableIntStateOf(0) }
    var controlsInteractionNonce by remember { mutableIntStateOf(0) }
    var menuOpenedByDpad by remember { mutableStateOf(false) }
    var initialControlsFocus by remember { mutableStateOf(ControlsInitialFocusTarget.FIRST_MENU_ITEM) }
    var nextEpDismissedForId by remember { mutableLongStateOf(-1L) }

    val isMenuOpen = controlsVisible || showChannelDrawer || showTrackDialog || showSpeedDialog || showVariantDialog
    val keyDispatcher = remember { TvPlayerKeyDispatcher() }

    var isPlaying by remember { mutableStateOf(false) }
    var mediaState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    val isBuffering = mediaState == Player.STATE_BUFFERING
    var playbackRequested by remember { mutableStateOf(false) }
    var hasRenderedFirstFrame by remember { mutableStateOf(false) }
    var isSeekableStream by remember { mutableStateOf(false) }
    var hasVodDuration by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    // Isolated progress StateFlow: updates every 1s WITHOUT recomposing PlayerScreen / PlayerView!
    val progressFlow = remember { MutableStateFlow(PlaybackProgressSnapshot()) }

    var currentBrightness by remember {
        val attr = context.findActivity()?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (attr in 0f..1f) attr else 0.5f)
    }

    val rootFocus = remember { FocusRequester() }
    val backButtonFocus = remember { FocusRequester() }
    val firstMenuItemFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val drawerFocus = remember { FocusRequester() }

    // Immersive fullscreen mode (hide Android status/nav bars on phone/tablet while watching)
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.let {
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(contentType, contentId, parentSeriesId, catchupStartMs) {
        viewModel.loadTarget(
            contentType = contentType,
            contentId = contentId,
            parentSeriesId = parentSeriesId,
            catchupStartMs = catchupStartMs,
            catchupDurationMin = catchupDurationMin,
            catchupTitle = catchupTitle
        )
    }

    if (state.requiresPin) {
        com.sintonia.iptv.ui.components.VerifyPinDialog(
            verify = viewModel::verifyPin,
            onVerified = viewModel::resumeProtectedPlayback,
            onDismiss = onBack
        )
    }

    val stream = state.stream
    // Reuse the same ExoPlayer + MediaCodec pipeline across channel zaps with identical profile/headers!
    val hasStream = stream != null
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val exoPlayer = remember(lifecycleOwner, hasStream, stream?.isLive, stream?.userAgent, stream?.referrer, state.bufferProfile) {
        if (stream == null) null
        else viewModel.playerFactory.createPlayer(
            isLive = stream.isLive,
            userAgent = stream.userAgent,
            referrer = stream.referrer,
            bufferProfile = state.bufferProfile
        )
    }

    LaunchedEffect(exoPlayer, stream?.contentId, stream?.url, state.retryNonce) {
        val player = exoPlayer ?: return@LaunchedEffect
        val activeStream = stream ?: return@LaunchedEffect
        mediaState = Player.STATE_IDLE
        hasRenderedFirstFrame = false
        hasVodDuration = false
        player.stop()
        if (activeStream.url.isBlank()) {
            viewModel.onStreamUnavailable()
            return@LaunchedEffect
        }
        player.setMediaItem(viewModel.playerFactory.buildMediaItem(activeStream.url, activeStream.title))
        if (activeStream.resumePositionMs > 0L) {
            player.seekTo(activeStream.resumePositionMs)
        }
        player.playWhenReady = true
        player.prepare()
        playbackRequested = player.playWhenReady
        mediaState = player.playbackState
    }

    val latestNextEpisode by rememberUpdatedState(state.nextEpisode)
    val latestNextEpDismissedForId by rememberUpdatedState(nextEpDismissedForId)

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val session = runCatching {
            MediaSession.Builder(context, player).setId("sintonia_${System.nanoTime()}").build()
        }.getOrNull()

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                mediaState = playbackState
                isSeekableStream = player.isCurrentMediaItemSeekable
                if (playbackState == Player.STATE_READY) {
                    val dur = player.duration.coerceAtLeast(0L)
                    if (dur > 0L) {
                        hasVodDuration = true
                        progressFlow.value = PlaybackProgressSnapshot(player.currentPosition.coerceAtLeast(0L), dur)
                    }
                    viewModel.onPlaybackRecovered()
                }
                if (playbackState == Player.STATE_ENDED && latestNextEpisode != null && latestNextEpDismissedForId != latestNextEpisode?.episodeId) {
                    viewModel.playNextEpisode()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playbackRequested = playWhenReady
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    viewModel.saveProgress(player.currentPosition, player.duration.coerceAtLeast(0L))
                }
            }

            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                mediaState = Player.STATE_IDLE
                viewModel.onPlaybackError(error.localizedMessage ?: "Falha na reprodução do stream.")
            }
        }
        player.addListener(listener)
        // Leaving the app (Home button, another app, screen off) stops the sound and frees the decoder.
        // Picture-in-picture only pauses the Activity, so it keeps playing.
        val isLive = stream?.isLive == true
        var resumeOnStart = false
        var stoppedInBackground = false
        val lifecycleObserver = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    resumeOnStart = player.playWhenReady
                    stoppedInBackground = true
                    player.pause()
                    player.stop()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (stoppedInBackground) {
                    stoppedInBackground = false
                    // Live returns to the live edge instead of where it was left
                    if (isLive) player.seekToDefaultPosition()
                    player.prepare()
                    if (resumeOnStart) player.play()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            viewModel.saveProgress(player.currentPosition, player.duration.coerceAtLeast(0L))
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            session?.release()
            player.release()
        }
    }

    LaunchedEffect(exoPlayer, state.playbackSpeed) {
        exoPlayer?.playbackParameters = PlaybackParameters(state.playbackSpeed)
    }

    LaunchedEffect(exoPlayer, state.aspectMode) {
        exoPlayer?.videoScalingMode = when (state.aspectMode) {
            AspectMode.ZOOM -> androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            AspectMode.FIT, AspectMode.FILL -> androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }
    }

    // Record live channel visit promptly after 2s of stable playback so Watch History is always up to date
    LaunchedEffect(isPlaying, state.currentChannel?.streamId) {
        if (isPlaying && state.currentChannel != null) {
            delay(2_000L)
            viewModel.saveProgress(0L, 0L)
        }
    }

    // Scope the timer to a single playback attempt. A retry can still show the reconnect banner.
    if (exoPlayer != null && playbackRequested && !hasRenderedFirstFrame &&
        !state.isLoading && state.errorMessage == null
    ) {
        androidx.compose.runtime.key(exoPlayer, stream?.contentId, stream?.url, state.retryNonce, mediaState) {
            val expectedState = mediaState
            FirstFrameWatchdog(
                playbackState = expectedState,
                hasLiveAlternatives = stream?.isLive == true && state.channelVariants.size > 1,
                videoFormat = { exoPlayer.videoFormat }
            ) { width, height, mimeType ->
                if (!hasRenderedFirstFrame && exoPlayer.playWhenReady && exoPlayer.playerError == null &&
                    exoPlayer.playbackState == expectedState
                ) {
                    exoPlayer.stop()
                    viewModel.onUnsupportedVideoCodecOrResolution(width, height, mimeType)
                }
            }
        }
    }

    // Isolated 1-second tick updating StateFlow (zero full-screen recomposition on Fire Stick!)
    LaunchedEffect(exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        var ticks = 0
        while (true) {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            progressFlow.value = PlaybackProgressSnapshot(pos, dur)
            isSeekableStream = player.isCurrentMediaItemSeekable
            if ((dur > 0L) != hasVodDuration) {
                hasVodDuration = dur > 0L
            }
            ticks++
            if (ticks % 10 == 0 && player.isPlaying) {
                viewModel.saveProgress(pos, dur)
            }
            delay(1_000L)
        }
    }

    // Manage deterministic TV / D-pad focus transitions when overlay state changes
    LaunchedEffect(
        controlsVisible,
        showChannelDrawer,
        showTrackDialog,
        showSpeedDialog,
        showVariantDialog,
        isScreenLocked,
        menuOpenedByDpad,
        initialControlsFocus
    ) {
        if (isTv || menuOpenedByDpad) {
            when {
                showChannelDrawer -> {
                    delay(60L)
                    runCatching { drawerFocus.requestFocus() }
                }
                controlsVisible && !showTrackDialog && !showSpeedDialog && !showVariantDialog && !isScreenLocked -> {
                    delay(60L)
                    when (initialControlsFocus) {
                        ControlsInitialFocusTarget.PLAY_PAUSE -> {
                            runCatching { playPauseFocus.requestFocus() }
                                .onFailure { runCatching { firstMenuItemFocus.requestFocus() } }
                        }
                        ControlsInitialFocusTarget.FIRST_MENU_ITEM -> {
                            runCatching { firstMenuItemFocus.requestFocus() }
                                .onFailure { runCatching { playPauseFocus.requestFocus() } }
                        }
                    }
                }
                !isMenuOpen -> {
                    runCatching { rootFocus.requestFocus() }
                }
            }
        }
    }

    // Auto-hide main controls overlay after 5s of inactivity (resets on D-pad navigation)
    LaunchedEffect(
        controlsVisible,
        showChannelDrawer,
        showTrackDialog,
        showSpeedDialog,
        showVariantDialog,
        isScreenLocked,
        controlsInteractionNonce
    ) {
        if (controlsVisible && !showChannelDrawer && !showTrackDialog && !showSpeedDialog && !showVariantDialog && !isScreenLocked) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(1_200L)
            gestureHud = null
        }
    }

    LaunchedEffect(channelZapNonce, isMenuOpen) {
        if (isMenuOpen) {
            showChannelZapOsd = false
        } else if (showChannelZapOsd) {
            delay(2_000L)
            showChannelZapOsd = false
        }
    }

    LaunchedEffect(showLockHint) {
        if (showLockHint) {
            delay(2_500L)
            showLockHint = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                val nativeEvent = keyEvent.nativeKeyEvent
                val isKeyDown = keyEvent.type == KeyEventType.KeyDown
                val isKeyUp = keyEvent.type == KeyEventType.KeyUp
                val overlayState = PlayerKeyOverlayState(
                    controlsVisible = controlsVisible,
                    showChannelDrawer = showChannelDrawer,
                    showTrackDialog = showTrackDialog,
                    showSpeedDialog = showSpeedDialog,
                    showVariantDialog = showVariantDialog,
                    isScreenLocked = isScreenLocked,
                    hasActiveChannel = state.currentChannel != null,
                    isVod = stream?.isLive == false
                )
                val action = keyDispatcher.onKeyEvent(
                    keyCode = nativeEvent.keyCode,
                    isKeyDown = isKeyDown,
                    isKeyUp = isKeyUp,
                    repeatCount = nativeEvent.repeatCount,
                    state = overlayState
                )
                when (action) {
                    PlayerKeyAction.PassThrough -> {
                        if (isKeyDown && controlsVisible && !showChannelDrawer && !showTrackDialog && !showSpeedDialog && !showVariantDialog) {
                            controlsInteractionNonce++
                        }
                        false
                    }
                    PlayerKeyAction.ConsumeOnly -> true
                    is PlayerKeyAction.ZapChannel -> {
                        showChannelZapOsd = true
                        channelZapNonce++
                        viewModel.zapChannel(action.delta)
                        true
                    }
                    is PlayerKeyAction.SeekVod -> {
                        exoPlayer?.let { player ->
                            val dur = player.duration.coerceAtLeast(0L)
                            val rawTarget = (player.currentPosition + action.deltaMs).coerceAtLeast(0L)
                            val targetMs = if (dur > 0L) rawTarget.coerceAtMost(dur) else rawTarget
                            player.seekTo(targetMs)
                            progressFlow.value = PlaybackProgressSnapshot(targetMs, dur)
                            gestureHud = GestureHudState(
                                kind = GestureHudKind.SEEK,
                                label = if (action.deltaMs < 0L) "-10s" else "+10s",
                                nonce = System.nanoTime()
                            )
                        }
                        true
                    }
                    PlayerKeyAction.OpenMenuAndFocusFirst -> {
                        menuOpenedByDpad = true
                        initialControlsFocus = ControlsInitialFocusTarget.FIRST_MENU_ITEM
                        controlsInteractionNonce++
                        controlsVisible = true
                        true
                    }
                    PlayerKeyAction.OpenControlsFocusPlayback -> {
                        menuOpenedByDpad = true
                        initialControlsFocus = ControlsInitialFocusTarget.PLAY_PAUSE
                        controlsInteractionNonce++
                        controlsVisible = true
                        true
                    }
                    PlayerKeyAction.ToggleMediaPlayPause -> {
                        exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
                        initialControlsFocus = ControlsInitialFocusTarget.PLAY_PAUSE
                        controlsInteractionNonce++
                        controlsVisible = true
                        true
                    }
                    is PlayerKeyAction.NumberDigit -> {
                        viewModel.onNumberDigit(action.digit)
                        true
                    }
                    PlayerKeyAction.HandleBack -> {
                        when {
                            isScreenLocked -> isScreenLocked = false
                            showVariantDialog -> showVariantDialog = false
                            showTrackDialog -> showTrackDialog = false
                            showSpeedDialog -> showSpeedDialog = false
                            showChannelDrawer -> showChannelDrawer = false
                            controlsVisible -> controlsVisible = false
                            else -> onBack()
                        }
                        true
                    }
                }
            }
            .focusRequester(rootFocus)
            .focusable()
            .pointerInput(isScreenLocked, showChannelDrawer, stream?.isLive, state.canTimeshift) {
                detectTapGestures(
                    onTap = {
                        if (isScreenLocked) {
                            showLockHint = true
                        } else if (showChannelDrawer) {
                            showChannelDrawer = false
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (isScreenLocked || isTv) return@detectTapGestures
                        val isLeft = offset.x < size.width / 2f
                        if (exoPlayer != null && (stream?.isLive == false || isSeekableStream)) {
                            val delta = if (isLeft) -10_000L else 10_000L
                            exoPlayer.seekTo((exoPlayer.currentPosition + delta).coerceAtLeast(0L))
                            gestureHud = GestureHudState(
                                kind = GestureHudKind.SEEK,
                                label = if (isLeft) "-10s" else "+10s"
                            )
                        } else if (isLeft && state.canTimeshift) {
                            viewModel.stepBackTimeshift(30L)
                            gestureHud = GestureHudState(GestureHudKind.SEEK, "-30s (Timeshift)")
                        }
                    }
                )
            }
            .pointerInput(isTv, isScreenLocked) {
                if (isTv) return@pointerInput
                var startedOnLeft = true
                var accumVolumeDelta = 0f
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        startedOnLeft = startOffset.x < size.width / 2f
                        accumVolumeDelta = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (isScreenLocked) return@detectVerticalDragGestures
                        val deltaFrac = -dragAmount / (size.height.coerceAtLeast(1) * 0.75f)
                        if (startedOnLeft) {
                            val next = (currentBrightness + deltaFrac).coerceIn(0.05f, 1f)
                            currentBrightness = next
                            context.findActivity()?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = next
                                win.attributes = lp
                            }
                            gestureHud = GestureHudState(
                                kind = GestureHudKind.BRIGHTNESS,
                                label = "Brilho ${(next * 100).toInt()}%",
                                fraction = next
                            )
                        } else if (audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            accumVolumeDelta += deltaFrac * maxVol
                            val step = accumVolumeDelta.toInt()
                            if (step != 0) {
                                accumVolumeDelta -= step
                                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val target = (cur + step).coerceIn(0, maxVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                val frac = target.toFloat() / maxVol.toFloat()
                                gestureHud = GestureHudState(
                                    kind = GestureHudKind.VOLUME,
                                    label = "Volume ${(frac * 100).toInt()}%",
                                    fraction = frac
                                )
                            } else {
                                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val frac = cur.toFloat() / maxVol.toFloat()
                                gestureHud = GestureHudState(
                                    kind = GestureHudKind.VOLUME,
                                    label = "Volume ${(frac * 100).toInt()}%",
                                    fraction = frac
                                )
                            }
                        }
                    }
                )
            }
    ) {
        if (exoPlayer != null) {
            val resizeMode = when (state.aspectMode) {
                AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                AspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        isFocusable = false
                        isFocusableInTouchMode = false
                        this.player = exoPlayer
                        this.resizeMode = resizeMode
                    }
                },
                update = { view ->
                    if (view.player != exoPlayer) view.player = exoPlayer
                    if (view.resizeMode != resizeMode) {
                        view.resizeMode = resizeMode
                        view.requestLayout()
                        view.invalidate()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Channel number OSD
        if (state.channelDigitsBuffer.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, SintoniaColors.Border),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(24.dp)
            ) {
                Text(
                    text = state.channelDigitsBuffer,
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                )
            }
        }

        // Lightweight non-interactive channel zap OSD (shown on direct Left/Right zap without opening menu)
        if (showChannelZapOsd && !isMenuOpen && state.channelDigitsBuffer.isEmpty()) {
            state.currentChannel?.let { ch ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SintoniaColors.SurfaceGlass,
                    border = BorderStroke(1.dp, SintoniaColors.Border),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(SintoniaColors.LiveRed)
                        )
                        Text(
                            text = "${ch.channelNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            color = SintoniaColors.TextSecondary
                        )
                        Text(
                            text = ch.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // OSD HUD (TV volume / mobile brightness / volume / seek)
        gestureHud?.let { hud ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, SintoniaColors.Border),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    val icon = when (hud.kind) {
                        GestureHudKind.BRIGHTNESS -> Icons.Rounded.Brightness6
                        GestureHudKind.VOLUME -> when {
                            (hud.fraction ?: 0f) <= 0.001f -> Icons.AutoMirrored.Rounded.VolumeOff
                            (hud.fraction ?: 0f) < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        }
                        GestureHudKind.SEEK -> Icons.Rounded.History
                    }
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Text(hud.label, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    hud.fraction?.let { frac ->
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .width(140.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }

        // Screen lock unlock chip
        if (isScreenLocked && showLockHint) {
            Surface(
                shape = RoundedCornerShape(50),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
                    .clickable {
                        isScreenLocked = false
                        controlsVisible = true
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Desbloquear tela", style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        if (isBuffering || state.isLoading) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Auto-reconnect pill
        state.reconnectMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(50),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, SintoniaColors.Border),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = SintoniaColors.Secondary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(msg, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        // Final error card
        state.errorMessage?.let { err ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SintoniaColors.SurfaceGlass,
                border = BorderStroke(1.dp, SintoniaColors.Border),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SintoniaColors.TextPrimary
                    )
                    Spacer(Modifier.height(16.dp))
                    TvPrimaryButton(
                        label = "Tentar novamente",
                        icon = Icons.Rounded.Refresh,
                        onClick = { viewModel.manualRetry() }
                    )
                }
            }
        }

        // Main Apple TV+ minimal Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !showChannelDrawer && !isScreenLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val showVodSeekBar = !(stream?.isLive == true && !isSeekableStream) && hasVodDuration
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xCC000000),
                            0.28f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1f to Color(0xE6000000)
                        )
                    )
            ) {
                // Top Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .then(if (!isTv) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    PlayerCircleIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Voltar",
                        onClick = onBack,
                        size = 42.dp,
                        modifier = Modifier
                            .focusRequester(backButtonFocus)
                            .focusProperties { down = playPauseFocus }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (stream?.isLive == true && !state.isInTimeshift) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(SintoniaColors.LiveRed)
                                )
                            } else if (state.isInTimeshift) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = SintoniaColors.Warning.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, SintoniaColors.Warning)
                                ) {
                                    Text(
                                        text = "TIMESHIFT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SintoniaColors.Warning,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = stream?.title.orEmpty(),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!stream?.subtitle.isNullOrBlank()) {
                            Text(
                                text = stream?.subtitle.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SintoniaColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerCircleIconButton(
                            icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorito",
                            iconTint = if (state.isFavorite) SintoniaColors.LiveRed else Color.White,
                            onClick = { viewModel.toggleFavorite() },
                            size = 42.dp,
                            modifier = Modifier.focusProperties { down = playPauseFocus }
                        )
                        if (!isTv) {
                            PlayerCircleIconButton(
                                icon = Icons.Rounded.Lock,
                                contentDescription = "Bloquear tela",
                                onClick = {
                                    isScreenLocked = true
                                    controlsVisible = false
                                    showLockHint = true
                                },
                                size = 42.dp
                            )
                        }
                        if (!isTv && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            PlayerCircleIconButton(
                                icon = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "PiP",
                                onClick = {
                                    context.findActivity()?.let { act ->
                                        val params = PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(16, 9))
                                            .setSourceRectHint(android.graphics.Rect().also { act.window.decorView.getGlobalVisibleRect(it) })
                                            .build()
                                        runCatching { act.enterPictureInPictureMode(params) }
                                    }
                                },
                                size = 42.dp
                            )
                        }
                    }
                }

                // Center Play/Pause/Seek with TV-visible focus
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    val centerVerticalFocusMod = Modifier.focusProperties {
                        up = backButtonFocus
                        if (showVodSeekBar) down = seekBarFocus
                    }
                    if (stream?.isLive == false || isSeekableStream) {
                        PlayerCircleIconButton(
                            icon = Icons.Rounded.Replay10,
                            contentDescription = "-10s",
                            onClick = {
                                exoPlayer?.let { player ->
                                    val dur = player.duration.coerceAtLeast(0L)
                                    val targetMs = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                                    player.seekTo(targetMs)
                                    progressFlow.value = PlaybackProgressSnapshot(targetMs, dur)
                                }
                            },
                            size = 54.dp,
                            modifier = centerVerticalFocusMod
                        )
                    } else if (state.canTimeshift) {
                        PlayerCircleIconButton(
                            icon = Icons.Rounded.Replay30,
                            contentDescription = "Voltar 30s",
                            onClick = { viewModel.stepBackTimeshift(30L) },
                            size = 54.dp,
                            modifier = centerVerticalFocusMod
                        )
                    }

                    PlayerCircleIconButton(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                        isPrimary = true,
                        onClick = { exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() } },
                        size = 68.dp,
                        modifier = Modifier
                            .focusRequester(playPauseFocus)
                            .then(centerVerticalFocusMod)
                    )

                    if (stream?.isLive == false || isSeekableStream) {
                        PlayerCircleIconButton(
                            icon = Icons.Rounded.Forward10,
                            contentDescription = "+10s",
                            onClick = {
                                exoPlayer?.let { player ->
                                    val dur = player.duration.coerceAtLeast(0L)
                                    val raw = player.currentPosition + 10_000L
                                    val targetMs = if (dur > 0L) raw.coerceAtMost(dur) else raw
                                    player.seekTo(targetMs)
                                    progressFlow.value = PlaybackProgressSnapshot(targetMs, dur)
                                }
                            },
                            size = 54.dp,
                            modifier = centerVerticalFocusMod
                        )
                    }
                }

                // Bottom Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .then(if (!isTv) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                ) {
                    if (stream?.isLive == true && !isSeekableStream) {
                        state.nowProgram?.let { nowProg ->
                            val now = System.currentTimeMillis()
                            val total = (nowProg.endEpochMs - nowProg.startEpochMs).coerceAtLeast(1L)
                            val frac = ((now - nowProg.startEpochMs).toFloat() / total).coerceIn(0f, 1f)
                            Text(
                                text = "Agora: ${nowProg.title} (${Formatters.formatTime(nowProg.startEpochMs)} – ${Formatters.formatTime(nowProg.endEpochMs)})",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { frac },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            state.nextProgram?.let { nextProg ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "A seguir: ${nextProg.title} (${Formatters.formatTime(nextProg.startEpochMs)})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SintoniaColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    } else {
                        // Isolated VOD seekbar: D-pad focusable & controllable on TV + touch draggable on mobile!
                        VodSeekBarSection(
                            progressFlow = progressFlow,
                            onSeek = { targetMs ->
                                exoPlayer?.let { player ->
                                    val dur = player.duration.coerceAtLeast(0L)
                                    val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
                                    player.seekTo(clamped)
                                    progressFlow.value = PlaybackProgressSnapshot(clamped, dur)
                                }
                                controlsInteractionNonce++
                            },
                            onTogglePlayPause = {
                                exoPlayer?.let { if (it.isPlaying) it.pause() else it.play() }
                                controlsInteractionNonce++
                            },
                            onScrubInteraction = { controlsInteractionNonce++ },
                            modifier = Modifier
                                .focusRequester(seekBarFocus)
                                .focusProperties { up = playPauseFocus }
                        )
                    }

                    // LazyRow prevents chip overflow/clipping on any phone or TV width
                    val firstOptionKey = when {
                        state.currentChannel != null -> "channels"
                        state.nextEpisode != null -> "next_ep"
                        else -> "tracks"
                    }
                    val chipUpFocusMod = Modifier.focusProperties {
                        up = if (showVodSeekBar) seekBarFocus else playPauseFocus
                    }
                    LazyRow(
                        contentPadding = PaddingValues(end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.currentChannel != null) {
                            item("channels") {
                                PlayerChipButton(
                                    icon = Icons.AutoMirrored.Rounded.List,
                                    label = "Canais",
                                    onClick = { showChannelDrawer = true },
                                    modifier = if (firstOptionKey == "channels") {
                                        Modifier.focusRequester(firstMenuItemFocus).then(chipUpFocusMod)
                                    } else chipUpFocusMod
                                )
                            }
                            if (state.channelVariants.size > 1) {
                                item("variants") {
                                    val currentQuality = state.channelVariants
                                        .firstOrNull { it.channel.streamId == state.currentChannel?.streamId }
                                        ?.qualityLabel ?: "Fonte"
                                    PlayerChipButton(
                                        icon = Icons.Rounded.Tune,
                                        label = currentQuality,
                                        onClick = { showVariantDialog = true },
                                        modifier = chipUpFocusMod
                                    )
                                }
                            }
                            if (state.previousChannelId != null) {
                                item("prev_ch") {
                                    PlayerChipButton(
                                        icon = Icons.Rounded.History,
                                        label = "Anterior",
                                        onClick = { viewModel.switchToLastChannel() },
                                        modifier = chipUpFocusMod
                                    )
                                }
                            }
                            if (state.isInTimeshift) {
                                item("return_live") {
                                    PlayerChipButton(
                                        icon = Icons.Rounded.LiveTv,
                                        label = "Ir para Ao Vivo",
                                        highlight = true,
                                        onClick = { viewModel.returnToLive() },
                                        modifier = chipUpFocusMod
                                    )
                                }
                            } else if (state.canTimeshift && state.nowProgram != null) {
                                item("restart") {
                                    PlayerChipButton(
                                        icon = Icons.Rounded.Replay,
                                        label = "Do início",
                                        onClick = { viewModel.restartCurrentProgram() },
                                        modifier = chipUpFocusMod
                                    )
                                }
                            }
                        }
                        if (state.nextEpisode != null) {
                            item("next_ep") {
                                PlayerChipButton(
                                    icon = Icons.Rounded.SkipNext,
                                    label = "Próximo ep.",
                                    onClick = { viewModel.playNextEpisode() },
                                    modifier = if (firstOptionKey == "next_ep") {
                                        Modifier.focusRequester(firstMenuItemFocus).then(chipUpFocusMod)
                                    } else chipUpFocusMod
                                )
                            }
                        }
                        item("tracks") {
                            PlayerChipButton(
                                icon = Icons.Rounded.Subtitles,
                                label = "Áudio/Legendas",
                                onClick = { showTrackDialog = true },
                                modifier = if (firstOptionKey == "tracks") {
                                    Modifier.focusRequester(firstMenuItemFocus).then(chipUpFocusMod)
                                } else chipUpFocusMod
                            )
                        }
                        if (stream?.isLive == false) {
                            item("speed") {
                                PlayerChipButton(
                                    icon = Icons.Rounded.Speed,
                                    label = "${state.playbackSpeed}x",
                                    onClick = { showSpeedDialog = true },
                                    modifier = chipUpFocusMod.widthIn(min = 96.dp)
                                )
                            }
                        }
                        item("aspect") {
                            PlayerChipButton(
                                icon = Icons.Rounded.AspectRatio,
                                label = state.aspectMode.label,
                                onClick = {
                                    val next = AspectMode.entries[(state.aspectMode.ordinal + 1) % AspectMode.entries.size]
                                    viewModel.cycleAspectMode()
                                    gestureHud = GestureHudState(
                                        kind = GestureHudKind.SEEK,
                                        label = "Tela: ${next.label}",
                                        nonce = System.nanoTime()
                                    )
                                },
                                modifier = chipUpFocusMod.widthIn(min = 148.dp)
                            )
                        }
                    }
                }
            }
        }

        // Isolated Next Episode Countdown Card (observes progressFlow independently)
        if (state.nextEpisode != null && stream?.isLive == false && !showChannelDrawer) {
            NextEpisodeCountdownOverlay(
                nextEpisode = state.nextEpisode!!,
                dismissedForId = nextEpDismissedForId,
                progressFlow = progressFlow,
                onPlayNow = { viewModel.playNextEpisode() },
                onDismiss = { nextEpDismissedForId = state.nextEpisode!!.episodeId },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(28.dp)
            )
        }

        // Full Live TV 2-Pane Overlay Drawer
        AnimatedVisibility(
            visible = showChannelDrawer,
            enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            FullLiveChannelDrawer(
                isTv = isTv,
                categories = state.liveCategories,
                channels = state.channels,
                favoriteIds = state.favoriteChannelIds,
                recentIds = state.recentChannelIds,
                currentPrograms = state.currentPrograms,
                currentChannel = state.currentChannel,
                drawerFocusRequester = drawerFocus,
                onSelectChannel = { ch ->
                    showChannelDrawer = false
                    controlsVisible = false
                    viewModel.selectChannel(ch)
                },
                onDismiss = { showChannelDrawer = false }
            )
        }

        // Audio / Subtitle Tracks Dialog (D-pad focusable)
        if (showTrackDialog && exoPlayer != null) {
            TrackSelectorOverlay(
                tracks = currentTracks,
                onSelectTrack = { group, trackIndex ->
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                        .setTrackTypeDisabled(group.type, false)
                        .build()
                    showTrackDialog = false
                },
                onDisableSubtitles = {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    showTrackDialog = false
                },
                onDismiss = { showTrackDialog = false }
            )
        }

        // Channel Source / Quality Variant Dialog (D-pad focusable)
        if (showVariantDialog && state.channelVariants.size > 1) {
            val variantFirstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (isTv || menuOpenedByDpad) {
                    delay(50L)
                    runCatching { variantFirstFocus.requestFocus() }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showVariantDialog = false }
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SintoniaColors.SurfaceGlass,
                    border = BorderStroke(1.dp, SintoniaColors.Border),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(350.dp)
                        .clickable(enabled = false) {}
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Fonte / Qualidade", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        state.channelVariants.forEachIndexed { idx, variant ->
                            TvSelectableDialogRow(
                                label = variant.channel.name,
                                trailing = variant.qualityLabel,
                                selected = variant.channel.streamId == state.currentChannel?.streamId,
                                onClick = {
                                    showVariantDialog = false
                                    viewModel.switchVariant(variant)
                                },
                                modifier = if (idx == 0) Modifier.focusRequester(variantFirstFocus) else Modifier
                            )
                        }
                    }
                }
            }
        }

        // Speed Dialog (D-pad focusable)
        if (showSpeedDialog) {
            val speedFirstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (isTv || menuOpenedByDpad) {
                    delay(50L)
                    runCatching { speedFirstFocus.requestFocus() }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showSpeedDialog = false }
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SintoniaColors.SurfaceGlass,
                    border = BorderStroke(1.dp, SintoniaColors.Border),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(260.dp)
                        .clickable(enabled = false) {}
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Velocidade", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEachIndexed { idx, spd ->
                            TvSelectableDialogRow(
                                label = "${spd}x",
                                selected = state.playbackSpeed == spd,
                                onClick = {
                                    viewModel.setPlaybackSpeed(spd)
                                    showSpeedDialog = false
                                },
                                modifier = if (idx == 0) Modifier.focusRequester(speedFirstFocus) else Modifier
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VodSeekBarSection(
    progressFlow: StateFlow<PlaybackProgressSnapshot>,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onScrubInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    if (progress.durationMs <= 0L) return

    val durationMs = progress.durationMs
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val density = LocalDensity.current

    var scrubPreviewMs by remember(durationMs) { mutableStateOf<Long?>(null) }
    var scrubOriginMs by remember(durationMs) { mutableStateOf<Long?>(null) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    // Commit any pending D-pad scrub if focus leaves the seekbar
    LaunchedEffect(focused) {
        if (!focused && scrubPreviewMs != null) {
            val target = scrubPreviewMs!!
            scrubPreviewMs = null
            scrubOriginMs = null
            onSeek(target)
        }
    }

    val displayedMs = (scrubPreviewMs ?: progress.positionMs).coerceIn(0L, durationMs)
    val fraction = (displayedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val deltaMs = if (scrubPreviewMs != null && scrubOriginMs != null) {
        scrubPreviewMs!! - scrubOriginMs!!
    } else null

    val trackHeight = if (focused || scrubPreviewMs != null) 6.dp else 4.dp
    val thumbSize = if (focused || scrubPreviewMs != null) 16.dp else 12.dp
    val thumbSizePx = with(density) { thumbSize.roundToPx() }
    val activeColor = if (focused || scrubPreviewMs != null) SintoniaColors.Secondary else Color.White

    fun commitPendingScrub() {
        val target = scrubPreviewMs ?: return
        scrubPreviewMs = null
        scrubOriginMs = null
        onSeek(target)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .then(
                if (focused) Modifier.border(1.5.dp, SintoniaColors.Secondary, RoundedCornerShape(12.dp))
                else Modifier
            )
            .onPreviewKeyEvent { keyEvent ->
                val nativeEvent = keyEvent.nativeKeyEvent
                val isKeyDown = keyEvent.type == KeyEventType.KeyDown
                val isKeyUp = keyEvent.type == KeyEventType.KeyUp
                when (nativeEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (isKeyDown) {
                            val base = scrubPreviewMs ?: progress.positionMs
                            if (scrubOriginMs == null) scrubOriginMs = progress.positionMs
                            scrubPreviewMs = VodSeekScrubber.nextPositionMs(
                                currentMs = base,
                                durationMs = durationMs,
                                direction = -1,
                                repeatCount = nativeEvent.repeatCount
                            )
                            onScrubInteraction()
                        } else if (isKeyUp) {
                            commitPendingScrub()
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (isKeyDown) {
                            val base = scrubPreviewMs ?: progress.positionMs
                            if (scrubOriginMs == null) scrubOriginMs = progress.positionMs
                            scrubPreviewMs = VodSeekScrubber.nextPositionMs(
                                currentMs = base,
                                durationMs = durationMs,
                                direction = 1,
                                repeatCount = nativeEvent.repeatCount
                            )
                            onScrubInteraction()
                        } else if (isKeyUp) {
                            commitPendingScrub()
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (isKeyDown && nativeEvent.repeatCount == 0) {
                            if (scrubPreviewMs != null) {
                                commitPendingScrub()
                            } else {
                                onTogglePlayPause()
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (isKeyDown && scrubPreviewMs != null) {
                            commitPendingScrub()
                        }
                        false
                    }
                    else -> false
                }
            }
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = if (focused) 12.dp else 4.dp, vertical = 6.dp)
    ) {
        // Interactive seekbar track + thumb (supports both TV D-pad and mobile touch drag/tap)
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { trackWidthPx = it.width }
                .pointerInput(durationMs, trackWidthPx) {
                    detectTapGestures { offset ->
                        if (trackWidthPx > 0) {
                            val tapFrac = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                            onSeek((tapFrac * durationMs).toLong())
                        }
                    }
                }
                .pointerInput(durationMs, trackWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            if (trackWidthPx > 0) {
                                scrubOriginMs = progress.positionMs
                                val frac = (startOffset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                                scrubPreviewMs = (frac * durationMs).toLong()
                                onScrubInteraction()
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (trackWidthPx > 0) {
                                change.consume()
                                val frac = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                                scrubPreviewMs = (frac * durationMs).toLong()
                                onScrubInteraction()
                            }
                        },
                        onDragEnd = { commitPendingScrub() },
                        onDragCancel = {
                            scrubPreviewMs = null
                            scrubOriginMs = null
                        }
                    )
                }
        ) {
            // Inactive track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.28f))
            )
            // Active track
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(activeColor)
            )
            // Thumb
            val usablePx = (trackWidthPx - thumbSizePx).coerceAtLeast(0)
            val thumbOffsetX = (usablePx * fraction).toInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetX, 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .then(
                        if (focused || scrubPreviewMs != null) {
                            Modifier.border(2.dp, SintoniaColors.Secondary, CircleShape)
                        } else Modifier
                    )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = Formatters.formatDurationMs(displayedMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (focused || scrubPreviewMs != null) Color.White else Color.White.copy(alpha = 0.92f)
                )
                if (deltaMs != null && deltaMs != 0L) {
                    val sign = if (deltaMs > 0L) "+" else "-"
                    Text(
                        text = "($sign${Formatters.formatDurationMs(kotlin.math.abs(deltaMs))})",
                        style = MaterialTheme.typography.labelSmall,
                        color = SintoniaColors.Secondary
                    )
                } else if (focused) {
                    Text(
                        text = "◀ ▶ Avançar / Retroceder",
                        style = MaterialTheme.typography.labelSmall,
                        color = SintoniaColors.Secondary
                    )
                }
            }
            Text(
                text = Formatters.formatDurationMs(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = SintoniaColors.TextSecondary
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun NextEpisodeCountdownOverlay(
    nextEpisode: EpisodeEntity,
    dismissedForId: Long,
    progressFlow: StateFlow<PlaybackProgressSnapshot>,
    onPlayNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val remainingMs = if (progress.durationMs > 0L) (progress.durationMs - progress.positionMs).coerceAtLeast(0L) else Long.MAX_VALUE
    val visible = progress.durationMs > 30_000L && remainingMs in 1L..20_000L && dismissedForId != nextEpisode.episodeId
    var countdownSec by remember(nextEpisode.episodeId) { mutableLongStateOf(10L) }

    LaunchedEffect(visible, nextEpisode.episodeId) {
        if (visible) {
            countdownSec = 10L
            while (countdownSec > 0L) {
                delay(1_000L)
                countdownSec--
            }
            onPlayNow()
        }
    }

    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
            modifier = Modifier.width(340.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Text(
                    text = "Próximo episódio em ${countdownSec}s",
                    style = MaterialTheme.typography.labelLarge,
                    color = SintoniaColors.Secondary
                )
                Text(
                    text = "T${nextEpisode.seasonNumber}:E${nextEpisode.episodeNumber} • ${nextEpisode.title}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { (1f - (countdownSec / 10f)).coerceIn(0f, 1f) },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPrimaryButton(
                        label = "Assistir agora",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = onPlayNow,
                        modifier = Modifier.weight(1f)
                    )
                    TvSecondaryButton(
                        label = "Cancelar",
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    iconTint: Color = Color.White
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        focused -> Color.White
        isPrimary -> Color.White.copy(alpha = 0.92f)
        else -> Color(0x99121216)
    }
    val fg = when {
        focused || isPrimary -> Color.Black
        else -> iconTint
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(
                if (focused) Modifier.border(2.5.dp, SintoniaColors.Secondary, CircleShape)
                else Modifier
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

@Composable
private fun FullLiveChannelDrawer(
    isTv: Boolean,
    categories: List<CategoryEntity>,
    channels: List<ChannelEntity>,
    favoriteIds: Set<Long>,
    recentIds: List<Long>,
    currentPrograms: Map<String, ProgramEntity>,
    currentChannel: ChannelEntity?,
    drawerFocusRequester: FocusRequester,
    onSelectChannel: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember(currentChannel?.categoryId) {
        mutableStateOf(
            currentChannel?.categoryId?.takeIf { it.isNotBlank() } ?: DrawerSpecialFilter.ALL
        )
    }

    val filteredChannels = remember(selectedFilter, channels, favoriteIds, recentIds) {
        when (selectedFilter) {
            DrawerSpecialFilter.ALL -> channels
            DrawerSpecialFilter.FAVORITES -> channels.filter { it.streamId in favoriteIds }
            DrawerSpecialFilter.RECENTS -> {
                val byId = channels.associateBy { it.streamId }
                recentIds.mapNotNull { byId[it] }
            }
            else -> channels.filter { it.categoryId == selectedFilter }
        }
    }

    val nowMs = System.currentTimeMillis()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val useTwoColumns = isTv || isLandscape
    val drawerWidth = when {
        isTv -> 620.dp
        isLandscape -> 520.dp
        else -> 360.dp
    }
    val groupsColWidth = if (isTv) 210.dp else 180.dp
    val channelsListState = rememberLazyListState()
    val groupsListState = rememberLazyListState()
    val focusTargetChannelId = remember(filteredChannels, currentChannel?.streamId) {
        filteredChannels.firstOrNull { it.streamId == currentChannel?.streamId }?.streamId
            ?: filteredChannels.firstOrNull()?.streamId
    }

    LaunchedEffect(useTwoColumns, selectedFilter) {
        if (useTwoColumns) {
            val catIdx = categories.indexOfFirst { it.categoryId == selectedFilter }
            if (catIdx >= 0) {
                groupsListState.scrollToItem(catIdx + 4) // header + Favorites + Recents + All
            }
        }
    }

    LaunchedEffect(selectedFilter, focusTargetChannelId) {
        val targetIndex = filteredChannels.indexOfFirst { it.streamId == focusTargetChannelId }
        if (targetIndex >= 0) {
            channelsListState.scrollToItem(targetIndex)
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = Color(0xEE08080A),
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidth)
                .then(if (!isTv) Modifier.windowInsetsPadding(WindowInsets.displayCutout) else Modifier)
        ) {
            if (useTwoColumns) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = groupsListState,
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .width(groupsColWidth)
                            .fillMaxHeight()
                            .background(Color(0x66000000))
                    ) {
                        item {
                            Text(
                                text = "Grupos",
                                style = MaterialTheme.typography.titleMedium,
                                color = SintoniaColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                        item(key = DrawerSpecialFilter.FAVORITES) {
                            DrawerCategoryRow(
                                label = "Favoritos (${favoriteIds.size})",
                                selected = selectedFilter == DrawerSpecialFilter.FAVORITES,
                                onClick = { selectedFilter = DrawerSpecialFilter.FAVORITES }
                            )
                        }
                        item(key = DrawerSpecialFilter.RECENTS) {
                            DrawerCategoryRow(
                                label = "Recentes",
                                selected = selectedFilter == DrawerSpecialFilter.RECENTS,
                                onClick = { selectedFilter = DrawerSpecialFilter.RECENTS }
                            )
                        }
                        item(key = DrawerSpecialFilter.ALL) {
                            DrawerCategoryRow(
                                label = "Todos os canais",
                                selected = selectedFilter == DrawerSpecialFilter.ALL,
                                onClick = { selectedFilter = DrawerSpecialFilter.ALL }
                            )
                        }
                        items(categories, key = { it.categoryId }) { cat ->
                            DrawerCategoryRow(
                                label = cat.name,
                                selected = selectedFilter == cat.categoryId,
                                onClick = { selectedFilter = cat.categoryId }
                            )
                        }
                    }

                    LazyColumn(
                        state = channelsListState,
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        item {
                            Text(
                                text = "Canais (${filteredChannels.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = SintoniaColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                        items(filteredChannels, key = { it.streamId }) { ch ->
                            val isSelected = ch.streamId == currentChannel?.streamId
                            DrawerChannelRow(
                                channel = ch,
                                program = currentPrograms[ch.epgChannelId],
                                isSelected = isSelected,
                                isFavorite = ch.streamId in favoriteIds,
                                nowMs = nowMs,
                                onClick = { onSelectChannel(ch) },
                                modifier = if (ch.streamId == focusTargetChannelId) {
                                    Modifier.focusRequester(drawerFocusRequester)
                                } else Modifier
                            )
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    Text("Canais ao vivo", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = DrawerSpecialFilter.FAVORITES) {
                            DrawerCompactTab("Favoritos (${favoriteIds.size})", selectedFilter == DrawerSpecialFilter.FAVORITES) {
                                selectedFilter = DrawerSpecialFilter.FAVORITES
                            }
                        }
                        item(key = DrawerSpecialFilter.RECENTS) {
                            DrawerCompactTab("Recentes", selectedFilter == DrawerSpecialFilter.RECENTS) {
                                selectedFilter = DrawerSpecialFilter.RECENTS
                            }
                        }
                        item(key = DrawerSpecialFilter.ALL) {
                            DrawerCompactTab("Todos", selectedFilter == DrawerSpecialFilter.ALL) {
                                selectedFilter = DrawerSpecialFilter.ALL
                            }
                        }
                        items(categories, key = { it.categoryId }) { cat ->
                            DrawerCompactTab(cat.name, selectedFilter == cat.categoryId) {
                                selectedFilter = cat.categoryId
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(state = channelsListState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filteredChannels, key = { it.streamId }) { ch ->
                            DrawerChannelRow(
                                channel = ch,
                                program = currentPrograms[ch.epgChannelId],
                                isSelected = ch.streamId == currentChannel?.streamId,
                                isFavorite = ch.streamId in favoriteIds,
                                nowMs = nowMs,
                                onClick = { onSelectChannel(ch) }
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(onClick = onDismiss)
        )
    }
}

@Composable
private fun DrawerCompactTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Color.White else SintoniaColors.SurfaceElevated,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.Black else SintoniaColors.TextSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun DrawerCategoryRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> Color.Black
        selected -> Color.White
        else -> SintoniaColors.TextSecondary
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DrawerChannelRow(
    channel: ChannelEntity,
    program: ProgramEntity?,
    isSelected: Boolean,
    isFavorite: Boolean,
    nowMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        focused -> Color.White
        isSelected -> Color.White.copy(alpha = 0.16f)
        else -> SintoniaColors.SurfaceElevated.copy(alpha = 0.7f)
    }
    val titleColor = if (focused) Color.Black else Color.White
    val subColor = if (focused) Color.Black.copy(alpha = 0.72f) else SintoniaColors.TextSecondary
    val progress = program?.let {
        val total = (it.endEpochMs - it.startEpochMs).coerceAtLeast(1L)
        ((nowMs - it.startEpochMs).toFloat() / total).coerceIn(0f, 1f)
    }
    val logoReq = remember(channel.logoUrl) {
        if (channel.logoUrl.isNotBlank()) SintoniaImages.logo(context, channel.logoUrl) else null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .then(
                if (isSelected && !focused) Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                else Modifier
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = channel.channelNumber.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = if (focused) Color.Black else SintoniaColors.TextSecondary,
            modifier = Modifier.width(34.dp)
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) Color.Black.copy(alpha = 0.08f) else SintoniaColors.SurfaceHighlight)
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(3.dp)
                )
            } else {
                Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = subColor, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (program != null) {
                Text(
                    text = program.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (progress != null) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (focused) Color.Black else Color.White,
                        trackColor = if (focused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
        }
        if (isFavorite) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = SintoniaColors.LiveRed,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun PlayerChipButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        focused -> Color.White
        highlight -> SintoniaColors.LiveRed
        else -> SintoniaColors.SurfaceGlass
    }
    val fg = when {
        focused -> Color.Black
        else -> Color.White
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        border = if (!focused && !highlight) BorderStroke(1.dp, SintoniaColors.Border) else null,
        modifier = modifier
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TrackSelectorOverlay(
    tracks: Tracks,
    onSelectTrack: (Tracks.Group, Int) -> Unit,
    onDisableSubtitles: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50L)
        runCatching { firstFocus.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(onClick = onDismiss)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier
                .align(Alignment.Center)
                .width(350.dp)
                .clickable(enabled = false) {}
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Áudio e legendas", style = MaterialTheme.typography.titleLarge, color = Color.White)

                val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                var assignedFirstFocus = false

                Text("Faixas de áudio", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                if (audioGroups.isEmpty()) {
                    Text("Padrão do stream", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextMuted)
                } else {
                    audioGroups.forEach { group ->
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val label = listOfNotNull(fmt.label, fmt.language).joinToString(" • ").ifBlank { "Áudio ${i + 1}" }
                            val rowMod = if (!assignedFirstFocus) {
                                assignedFirstFocus = true
                                Modifier.focusRequester(firstFocus)
                            } else Modifier
                            TvSelectableDialogRow(
                                label = label,
                                selected = group.isTrackSelected(i),
                                onClick = { onSelectTrack(group, i) },
                                modifier = rowMod
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("Legendas", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                val disableMod = if (!assignedFirstFocus) {
                    assignedFirstFocus = true
                    Modifier.focusRequester(firstFocus)
                } else Modifier
                TvSelectableDialogRow(
                    label = "Desativadas",
                    selected = textGroups.none { g -> (0 until g.length).any { g.isTrackSelected(it) } },
                    onClick = onDisableSubtitles,
                    modifier = disableMod
                )
                textGroups.forEach { group ->
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = listOfNotNull(fmt.label, fmt.language).joinToString(" • ").ifBlank { "Legenda ${i + 1}" }
                        TvSelectableDialogRow(
                            label = label,
                            selected = group.isTrackSelected(i),
                            onClick = { onSelectTrack(group, i) }
                        )
                    }
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
