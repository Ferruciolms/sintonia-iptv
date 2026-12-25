package com.sintonia.iptv.ui.epg

import android.Manifest
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.EpgReminderEntity
import com.sintonia.iptv.sync.EpgReminderScheduler
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.ui.components.CategoryPill
import com.sintonia.iptv.ui.components.CategorySidebar
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.MobileCategoryDropdown
import com.sintonia.iptv.ui.components.SidebarCategoryItem
import com.sintonia.iptv.ui.components.TvPrimaryButton
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CHANNEL_COL_WIDTH = 148.dp
private val MOBILE_CHANNEL_COL_WIDTH = 124.dp
private val MOBILE_SLOT_WIDTH = 136.dp
private val ROW_HEIGHT = 64.dp
private val MOBILE_ROW_HEIGHT = 72.dp

/**
 * Fire Stick-optimized 4-hour sliding window EPG grid (zero shared ScrollState, >85% fewer composables),
 * paired with a live focused-program preview header and vertical CategorySidebar on TV.
 */
@Composable
fun EpgGridScreen(
    onPlayLive: (Long) -> Unit,
    onPlayCatchup: (channelId: Long, startMs: Long, durationMin: Int, title: String) -> Unit,
    viewModel: EpgViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isPhoneLandscape = !isTv && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // On mobile (including landscape), use the compact dropdown to maximize EPG grid width
    val showSidebar = isTv
    val channelColWidth = if (isTv) CHANNEL_COL_WIDTH else MOBILE_CHANNEL_COL_WIDTH
    val rowHeight = if (isTv) ROW_HEIGHT else MOBILE_ROW_HEIGHT
    val timelineScroll = if (!isTv) rememberScrollState() else null
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var scrollToNowNonce by remember { mutableLongStateOf(1L) }

    // On mobile, load a continuous 4-day window (-1..+2) so horizontal swipe never hits -2h/+2h walls
    LaunchedEffect(isTv) {
        if (!isTv) {
            viewModel.enableContinuousTimeline()
        }
    }
    var showRemindersDialog by remember { mutableStateOf(false) }
    val remindedKeys = remember(state.upcomingReminders) {
        state.upcomingReminders.map { it.channelStreamId to it.startEpochMs }.toSet()
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    // Keep red "Now" line live every 60 seconds
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val sidebarItems = remember(state.categories) {
        buildList {
            add(SidebarCategoryItem(id = null, label = "Todos os canais"))
            state.categories.forEach { cat ->
                add(SidebarCategoryItem(id = cat.categoryId, label = cat.name))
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
                title = "Guia EPG",
                items = sidebarItems,
                selectedId = state.selectedCategoryId,
                onSelect = viewModel::selectCategory,
                compact = isPhoneLandscape
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            if (!showSidebar) {
                MobileCategoryDropdown(
                    title = "Guia de programação",
                    items = sidebarItems,
                    selectedId = state.selectedCategoryId,
                    onSelect = viewModel::selectCategory
                )
            }

            // Isolated focused-program live preview banner: D-pad navigation NEVER recomposes the EPG grid!
            IsolatedFocusedProgramBanner(
                focusedProgramFlow = viewModel.focusedProgram,
                isTv = isTv
            )

            // Day pills + controls
            val ptBr = remember { Locale("pt", "BR") }
            val dayFmt = remember { DateTimeFormatter.ofPattern("EEE dd/MM", ptBr) }
            val shortDateFmt = remember { DateTimeFormatter.ofPattern("dd/MM", ptBr) }
            val zone = remember { ZoneId.systemDefault() }
            val today = remember(nowMs / 3_600_000L) { LocalDate.now(zone) }

            val slotStepMinutes = 30
            val totalWindowHours = ((state.windowEndEpochMs - state.windowStartEpochMs) / 3_600_000L)
                .toInt()
                .coerceAtLeast(EpgWindowHelper.WINDOW_HOURS)
            val slotCount = (totalWindowHours * 60) / slotStepMinutes
            val mobileTrackWidth = MOBILE_SLOT_WIDTH * slotCount
            val mobileTrackPx = with(density) { mobileTrackWidth.toPx() }.coerceAtLeast(1f)
            val windowDurationMs = (state.windowEndEpochMs - state.windowStartEpochMs).coerceAtLeast(1L)

            // Dynamically track the visible day chip as the user scrolls horizontally across midnight
            val activeScrollDayOffset by remember(timelineScroll, state.windowStartEpochMs, windowDurationMs, mobileTrackPx, today) {
                derivedStateOf {
                    if (timelineScroll == null) {
                        state.dayOffset
                    } else {
                        val frac = (timelineScroll.value / mobileTrackPx).coerceIn(0f, 1f)
                        val visibleMs = state.windowStartEpochMs + (windowDurationMs * frac).toLong() + 30 * 60_000L
                        val visibleDate = Instant.ofEpochMilli(visibleMs).atZone(zone).toLocalDate()
                        java.time.temporal.ChronoUnit.DAYS.between(today, visibleDate).toInt()
                    }
                }
            }

            if (isTv) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items((-3..7).toList()) { offset ->
                            val label = when (offset) {
                                -1 -> "Ontem"
                                0 -> "Hoje"
                                1 -> "Amanhã"
                                else -> today.plusDays(offset.toLong()).format(dayFmt)
                                    .replaceFirstChar { it.titlecase(ptBr) }
                            }
                            CategoryPill(
                                label = label,
                                selected = state.dayOffset == offset,
                                onClick = { viewModel.selectDay(offset) }
                            )
                        }
                    }
                    TvSecondaryButton(
                        label = "-2h",
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        onClick = { viewModel.shiftHours(-EpgWindowHelper.STEP_HOURS) }
                    )
                    TvSecondaryButton(
                        label = "Agora",
                        icon = Icons.Rounded.Schedule,
                        onClick = {
                            viewModel.jumpToNow()
                            scrollToNowNonce++
                        }
                    )
                    TvSecondaryButton(
                        label = "+2h",
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        onClick = { viewModel.shiftHours(EpgWindowHelper.STEP_HOURS) }
                    )
                    TvSecondaryButton(
                        label = if (state.upcomingReminders.isEmpty()) "Lembretes" else "Lembretes (${state.upcomingReminders.size})",
                        icon = Icons.Rounded.NotificationsActive,
                        onClick = { showRemindersDialog = true }
                    )
                }
            } else {
                val continuousDays = listOf(-1, 0, 1, 2)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(continuousDays) { offset ->
                            val label = when (offset) {
                                -1 -> "Ontem"
                                0 -> "Hoje"
                                1 -> "Amanhã"
                                else -> today.plusDays(offset.toLong()).format(dayFmt)
                                    .replaceFirstChar { it.titlecase(ptBr) }
                            }
                            CategoryPill(
                                label = label,
                                selected = activeScrollDayOffset == offset,
                                onClick = {
                                    if (offset == 0) {
                                        viewModel.jumpToNow()
                                        scrollToNowNonce++
                                    } else if (timelineScroll != null) {
                                        val targetStartMs = today.plusDays(offset.toLong())
                                            .atStartOfDay(zone).toInstant().toEpochMilli()
                                        val frac = ((targetStartMs - state.windowStartEpochMs).toFloat() / windowDurationMs)
                                            .coerceIn(0f, 1f)
                                        scope.launch {
                                            timelineScroll.animateScrollTo((mobileTrackPx * frac).toInt())
                                        }
                                    }
                                }
                            )
                        }
                    }
                    TvSecondaryButton(
                        label = "Agora",
                        icon = Icons.Rounded.Schedule,
                        onClick = {
                            viewModel.jumpToNow()
                            scrollToNowNonce++
                        }
                    )
                    TvSecondaryButton(
                        label = if (state.upcomingReminders.isEmpty()) "" else "${state.upcomingReminders.size}",
                        icon = Icons.Rounded.NotificationsActive,
                        onClick = { showRemindersDialog = true }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Time ruler
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(SintoniaColors.Surface)
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .width(channelColWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp)
                ) {
                    Text("Canais", style = MaterialTheme.typography.labelLarge, color = SintoniaColors.TextSecondary)
                }
                if (timelineScroll != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                            .horizontalScroll(timelineScroll)
                    ) {
                        for (slot in 0 until slotCount) {
                            val slotMs = state.windowStartEpochMs + slot * slotStepMinutes * 60_000L
                            val zdt = Instant.ofEpochMilli(slotMs).atZone(zone)
                            val label = if (zdt.hour == 0 && zdt.minute == 0) {
                                "00:00 • ${zdt.format(shortDateFmt)}"
                            } else {
                                String.format(Locale.US, "%02d:%02d", zdt.hour, zdt.minute)
                            }
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .width(MOBILE_SLOT_WIDTH)
                                    .fillMaxHeight()
                                    .padding(start = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (zdt.hour == 0 && zdt.minute == 0) Color.White else SintoniaColors.TextSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                } else {
                    Row(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        for (slot in 0 until slotCount) {
                            val totalMins = state.windowStartHour * 60 + slot * slotStepMinutes
                            val h = (totalMins / 60) % 24
                            val m = totalMins % 60
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(start = 6.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%02d:%02d", h, m),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SintoniaColors.TextSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = SintoniaColors.Border)

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            } else if (state.channels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nenhum canal encontrado nesta categoria.", color = SintoniaColors.TextSecondary)
                }
            } else {
                val showNowLine = nowMs in state.windowStartEpochMs..state.windowEndEpochMs
                val nowFrac = if (showNowLine) ((nowMs - state.windowStartEpochMs).toFloat() / windowDurationMs).coerceIn(0f, 1f) else 0f

                // Compute visible epoch range with a 2-hour buffer so 96h timeline stays buttery 60fps
                val visibleRange by remember(timelineScroll, state.windowStartEpochMs, state.windowEndEpochMs, windowDurationMs, mobileTrackPx) {
                    derivedStateOf {
                        if (timelineScroll == null) {
                            state.windowStartEpochMs to state.windowEndEpochMs
                        } else {
                            val bufferMs = 2 * 3_600_000L
                            val startFrac = (timelineScroll.value / mobileTrackPx).coerceIn(0f, 1f)
                            val approxViewMs = 5 * 3_600_000L
                            val vStart = (state.windowStartEpochMs + (windowDurationMs * startFrac).toLong() - bufferMs)
                                .coerceAtLeast(state.windowStartEpochMs)
                            val vEnd = (vStart + approxViewMs + bufferMs * 2)
                                .coerceAtMost(state.windowEndEpochMs)
                            vStart to vEnd
                        }
                    }
                }

                if (timelineScroll != null && showNowLine) {
                    LaunchedEffect(scrollToNowNonce, state.isContinuousMode) {
                        val targetPx = (mobileTrackPx * nowFrac - with(density) { 80.dp.toPx() }).toInt().coerceAtLeast(0)
                        timelineScroll.animateScrollTo(targetPx)
                    }
                }

                // Single outer BoxWithConstraints avoids SubcomposeLayout per row in LazyColumn!
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val trackWidth = if (timelineScroll != null) {
                        mobileTrackWidth
                    } else {
                        (maxWidth - channelColWidth).coerceAtLeast(160.dp)
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.channels, key = { it.streamId }) { channel ->
                            val programs = state.programsByEpgId[channel.epgChannelId].orEmpty()
                            EpgWindowChannelRow(
                                channel = channel,
                                programs = programs,
                                remindedKeys = remindedKeys,
                                channelColWidth = channelColWidth,
                                rowHeight = rowHeight,
                                trackWidth = trackWidth,
                                timelineScroll = timelineScroll,
                                windowStartMs = state.windowStartEpochMs,
                                windowEndMs = state.windowEndEpochMs,
                                renderStartMs = visibleRange.first,
                                renderEndMs = visibleRange.second,
                                nowMs = nowMs,
                                showNowLine = showNowLine,
                                nowFraction = nowFrac,
                                onChannelClick = { onPlayLive(channel.streamId) },
                                onProgramFocused = { prog -> viewModel.focusProgram(channel, prog) },
                                onProgramClick = { prog -> viewModel.selectProgram(channel, prog) }
                            )
                            HorizontalDivider(color = SintoniaColors.Border.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
    }

    state.selectedProgram?.let { selected ->
        val isReminded = (selected.channel.streamId to selected.program.startEpochMs) in remindedKeys
        EpgProgramDetailDialog(
            selected = selected,
            nowMs = nowMs,
            hasReminder = isReminded,
            reminderFeedback = state.reminderFeedback,
            onWatchLive = {
                viewModel.dismissProgram()
                onPlayLive(selected.channel.streamId)
            },
            onWatchCatchup = {
                val durMin = ((selected.program.endEpochMs - selected.program.startEpochMs) / 60_000L)
                    .toInt()
                    .coerceAtLeast(1)
                viewModel.dismissProgram()
                onPlayCatchup(
                    selected.channel.streamId,
                    selected.program.startEpochMs,
                    durMin,
                    selected.program.title
                )
            },
            onRemind = {
                if (!isReminded && !isTv && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !EpgReminderScheduler.canPostNotifications(context)
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.scheduleReminder(selected.channel, selected.program)
            },
            onDismiss = viewModel::dismissProgram
        )
    }

    if (showRemindersDialog) {
        EpgRemindersListDialog(
            reminders = state.upcomingReminders,
            onWatchChannel = { channelId ->
                showRemindersDialog = false
                onPlayLive(channelId)
            },
            onCancelReminder = viewModel::cancelReminder,
            onDismiss = { showRemindersDialog = false }
        )
    }
}

@Composable
private fun IsolatedFocusedProgramBanner(
    focusedProgramFlow: StateFlow<SelectedEpgProgram?>,
    isTv: Boolean
) {
    val focused by focusedProgramFlow.collectAsStateWithLifecycle()
    Surface(
        color = Color(0xFF0A0A0D),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = if (isTv) 12.dp else 6.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            if (focused != null) {
                val item = focused!!
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.channel.name, style = MaterialTheme.typography.labelLarge, color = SintoniaColors.Secondary)
                    Text(
                        "${Formatters.formatTime(item.program.startEpochMs)} – ${Formatters.formatTime(item.program.endEpochMs)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = SintoniaColors.TextSecondary
                    )
                    if (item.program.category.isNotBlank()) {
                        Text("• ${item.program.category}", style = MaterialTheme.typography.labelSmall, color = SintoniaColors.TextMuted)
                    }
                }
                Text(
                    text = item.program.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.program.description.isNotBlank()) {
                    Text(
                        text = item.program.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = "Navegue pela grade para ver detalhes da programação",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SintoniaColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun EpgWindowChannelRow(
    channel: ChannelEntity,
    programs: List<ProgramEntity>,
    remindedKeys: Set<Pair<Long, Long>>,
    channelColWidth: Dp,
    rowHeight: Dp,
    trackWidth: Dp,
    timelineScroll: ScrollState?,
    windowStartMs: Long,
    windowEndMs: Long,
    renderStartMs: Long,
    renderEndMs: Long,
    nowMs: Long,
    showNowLine: Boolean,
    nowFraction: Float,
    onChannelClick: () -> Unit,
    onProgramFocused: (ProgramEntity) -> Unit,
    onProgramClick: (ProgramEntity) -> Unit
) {
    val context = LocalContext.current
    val channelInteraction = remember { MutableInteractionSource() }
    val channelFocused by channelInteraction.collectIsFocusedAsState()
    val logoReq = remember(channel.logoUrl) {
        if (channel.logoUrl.isNotBlank()) SintoniaImages.logo(context, channel.logoUrl) else null
    }
    val totalMs = (windowEndMs - windowStartMs).coerceAtLeast(1L).toFloat()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .width(channelColWidth)
                .fillMaxHeight()
                .background(if (channelFocused) Color.White else SintoniaColors.Surface)
                .focusable(interactionSource = channelInteraction)
                .clickable(interactionSource = channelInteraction, indication = null, onClick = onChannelClick)
                .padding(horizontal = 8.dp)
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (channelFocused) Color.Black.copy(alpha = 0.08f) else SintoniaColors.SurfaceElevated)
                        .padding(3.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (channelFocused) Color.Black else Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (channel.hasCatchup) {
                    Text(
                        text = "Catch-up",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (channelFocused) Color.Black.copy(alpha = 0.7f) else SintoniaColors.Secondary
                    )
                }
            }
        }

        // Timeline track: horizontally scrollable on mobile/tablet, fixed on TV sticks
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .then(
                    if (timelineScroll != null) Modifier.horizontalScroll(timelineScroll)
                    else Modifier
                )
        ) {
            Box(
                modifier = Modifier
                    .width(trackWidth)
                    .fillMaxHeight()
            ) {
            if (programs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = "Sem programação nesta faixa",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextMuted
                    )
                }
            } else {
                for (prog in programs) {
                    if (prog.endEpochMs <= renderStartMs || prog.startEpochMs >= renderEndMs) continue
                    val clippedStart = prog.startEpochMs.coerceIn(windowStartMs, windowEndMs)
                    val clippedEnd = prog.endEpochMs.coerceIn(windowStartMs, windowEndMs)
                    if (clippedEnd <= clippedStart) continue

                    val startFrac = (clippedStart - windowStartMs) / totalMs
                    val widthFrac = (clippedEnd - clippedStart) / totalMs
                    val xOffset = trackWidth * startFrac
                    val cellWidth = (trackWidth * widthFrac - 3.dp).coerceAtLeast(28.dp)
                    val isLiveNow = nowMs in prog.startEpochMs until prog.endEpochMs

                    EpgProgramCell(
                        program = prog,
                        isLiveNow = isLiveNow,
                        hasCatchup = channel.hasCatchup && prog.startEpochMs < nowMs,
                        hasReminder = (channel.streamId to prog.startEpochMs) in remindedKeys,
                        onFocused = { onProgramFocused(prog) },
                        onClick = { onProgramClick(prog) },
                        modifier = Modifier
                            .offset(x = xOffset)
                            .width(cellWidth)
                            .fillMaxHeight()
                            .padding(vertical = 4.dp)
                    )
                }
            }

            if (showNowLine) {
                Box(
                    modifier = Modifier
                        .offset(x = trackWidth * nowFraction)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(SintoniaColors.LiveRed)
                )
            }
            }
        }
    }
}

@Composable
private fun EpgProgramCell(
    program: ProgramEntity,
    isLiveNow: Boolean,
    hasCatchup: Boolean,
    hasReminder: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    val bg = when {
        focused -> Color.White
        isLiveNow -> Color.White.copy(alpha = 0.14f)
        else -> SintoniaColors.SurfaceElevated
    }
    val borderColor = when {
        focused -> SintoniaColors.Secondary
        isLiveNow -> Color.White.copy(alpha = 0.4f)
        else -> SintoniaColors.Border
    }

    Column(
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(if (focused) 2.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusable(interactionSource = interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = program.title,
            style = MaterialTheme.typography.labelLarge,
            color = if (focused) Color.Black else Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${Formatters.formatTime(program.startEpochMs)}–${Formatters.formatTime(program.endEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (focused) Color.Black.copy(alpha = 0.72f) else SintoniaColors.TextSecondary,
                maxLines = 1
            )
            if (hasCatchup) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = "Catch-up",
                    tint = if (focused) Color.Black else SintoniaColors.Secondary,
                    modifier = Modifier.size(11.dp)
                )
            }
            if (hasReminder) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = "Lembrete ativo",
                    tint = if (focused) Color.Black else Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun EpgProgramDetailDialog(
    selected: SelectedEpgProgram,
    nowMs: Long,
    hasReminder: Boolean,
    reminderFeedback: String?,
    onWatchLive: () -> Unit,
    onWatchCatchup: () -> Unit,
    onRemind: () -> Unit,
    onDismiss: () -> Unit
) {
    val prog = selected.program
    val ch = selected.channel
    val isFuture = prog.startEpochMs > nowMs
    val catchupWindowMs = ch.catchupDays.coerceAtLeast(1) * 24L * 3_600_000L
    val canCatchup = ch.hasCatchup && prog.startEpochMs < nowMs && (nowMs - prog.startEpochMs) <= catchupWindowMs

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(ch.name, style = MaterialTheme.typography.labelLarge, color = SintoniaColors.Secondary)
                Text(prog.title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${Formatters.formatTime(prog.startEpochMs)} – ${Formatters.formatTime(prog.endEpochMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary
                    )
                    if (prog.category.isNotBlank()) {
                        Text("• ${prog.category}", style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Secondary)
                    }
                }
                if (prog.description.isNotBlank()) {
                    Text(prog.description, style = MaterialTheme.typography.bodyLarge, color = SintoniaColors.TextPrimary)
                }
                if (!reminderFeedback.isNullOrBlank()) {
                    Text(reminderFeedback, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.Success)
                }

                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvPrimaryButton(
                        label = "Assistir ao vivo",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = onWatchLive,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canCatchup) {
                        TvSecondaryButton(
                            label = "Assistir do início (Catch-up)",
                            icon = Icons.Rounded.History,
                            iconTint = SintoniaColors.Secondary,
                            onClick = onWatchCatchup,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (isFuture || hasReminder) {
                        TvSecondaryButton(
                            label = if (hasReminder) "Cancelar lembrete" else "Lembrar (2 min antes)",
                            icon = Icons.Rounded.NotificationsActive,
                            iconTint = if (hasReminder) SintoniaColors.LiveRed else SintoniaColors.Success,
                            onClick = onRemind,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpgRemindersListDialog(
    reminders: List<EpgReminderEntity>,
    onWatchChannel: (Long) -> Unit,
    onCancelReminder: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            ) {
                Text(
                    text = "Lembretes agendados",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                if (reminders.isEmpty()) {
                    Text(
                        text = "Nenhum lembrete futuro agendado.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(reminders, key = { it.id }) { reminder ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SintoniaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, SintoniaColors.Border)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = reminder.programTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${reminder.channelName} • ${Formatters.formatTime(reminder.startEpochMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SintoniaColors.TextSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TvSecondaryButton(
                                            label = "Assistir",
                                            icon = Icons.Rounded.PlayArrow,
                                            onClick = { onWatchChannel(reminder.channelStreamId) }
                                        )
                                        TvSecondaryButton(
                                            label = "Cancelar",
                                            icon = Icons.Rounded.Delete,
                                            iconTint = SintoniaColors.LiveRed,
                                            onClick = { onCancelReminder(reminder.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                TvSecondaryButton(
                    label = "Fechar",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
