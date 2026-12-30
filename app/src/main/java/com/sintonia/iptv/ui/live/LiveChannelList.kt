package com.sintonia.iptv.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sintonia.iptv.SintoniaImages
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.ui.components.FocusableCard
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.launch

internal class LiveRowActions(
    val onPlay: (ChannelEntity) -> Unit,
    val onRemind: (ChannelEntity, ProgramEntity) -> Unit,
    /** Held OK or long touch; the program is null on the channel cell. */
    val onOptions: (GroupedChannel, ProgramEntity?) -> Unit,
    /** TV: Left on the channel cell goes back to the categories. */
    val onLeaveLeft: () -> Unit,
    /** TV: the cursor moved; the program is null on the channel cell. */
    val onFocus: (GroupedChannel, ProgramEntity?) -> Unit = { _, _ -> }
)

private val RowHeight = 68.dp
private val CellGap = 1.dp
private val CellShape = RoundedCornerShape(3.dp)
private val ChannelColor = Color(0xFF0F0F13)
private val OnAirColor = Color(0xFF202027)
private val LaterColor = Color(0xFF15151A)

/**
 * One row per channel: the channel, then its guide going right: now, next, later. The rows sit
 * edge to edge as one table, with programs of the same width however long they are.
 */
@Composable
internal fun LiveChannelList(
    groups: List<GroupedChannel>,
    guides: ChannelGuideCache,
    favoriteIds: Set<Long>,
    reminderKeys: Set<Pair<Long, Long>>,
    isLocked: (ChannelEntity) -> Boolean,
    nowMs: Long,
    isTv: Boolean,
    isPortrait: Boolean,
    listState: LazyListState,
    actions: LiveRowActions,
    modifier: Modifier = Modifier,
    /** Lets the video behind the list show through. */
    translucent: Boolean = false,
    /** Row whose channel cell can be given the cursor from outside, by its key. */
    focusTarget: Pair<String, FocusRequester>? = null
) {
    // Row that holds the TV cursor: the other rows go back to "now"
    var activeRow by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(modifier) {
        val channelWidth: Dp
        val programWidth: Dp
        when {
            isTv -> {
                channelWidth = 176.dp
                // Three programs on screen: now, next and later
                programWidth = ((maxWidth - channelWidth - CellGap * 6) / 3).coerceIn(130.dp, 240.dp)
            }
            isPortrait -> {
                channelWidth = 132.dp
                programWidth = ((maxWidth - channelWidth) / 1.5f).coerceIn(140.dp, 230.dp)
            }
            else -> {
                channelWidth = 150.dp
                programWidth = ((maxWidth - channelWidth) / 2.4f).coerceIn(140.dp, 230.dp)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(CellGap)
        ) {
            items(groups, key = { it.canonicalKey }) { group ->
                val channel = group.primary
                val locked = isLocked(channel)
                val epgId = channel.epgChannelId
                val guide = if (locked || epgId.isBlank()) null else guides.guide(epgId)
                if (!locked) {
                    LaunchedEffect(epgId, nowMs, guide == null) { guides.ensure(epgId) }
                }
                val programs = remember(guide, nowMs) {
                    guide?.programs?.filter { it.endEpochMs > nowMs }.orEmpty()
                }
                LiveChannelRow(
                    group = group,
                    programs = programs,
                    emptyText = when {
                        locked -> "Bloqueado por PIN"
                        guide == null && epgId.isNotBlank() -> "Carregando…"
                        else -> "Sem programação"
                    },
                    isFavorite = group.variants.any { it.channel.streamId in favoriteIds },
                    isLocked = locked,
                    reminderKeys = reminderKeys,
                    nowMs = nowMs,
                    isTv = isTv,
                    channelWidth = channelWidth,
                    programWidth = programWidth,
                    anotherRowActive = activeRow != null && activeRow != group.canonicalKey,
                    onFocused = { activeRow = group.canonicalKey },
                    onNearEnd = { guides.ensure(epgId, more = true) },
                    actions = actions,
                    cellAlpha = if (translucent) 0.74f else 1f,
                    externalFocus = focusTarget?.takeIf { it.first == group.canonicalKey }?.second
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class) // FocusRequester.Cancel
@Composable
private fun LiveChannelRow(
    group: GroupedChannel,
    programs: List<ProgramEntity>,
    emptyText: String,
    isFavorite: Boolean,
    isLocked: Boolean,
    reminderKeys: Set<Pair<Long, Long>>,
    nowMs: Long,
    isTv: Boolean,
    channelWidth: Dp,
    programWidth: Dp,
    anotherRowActive: Boolean,
    onFocused: () -> Unit,
    onNearEnd: () -> Unit,
    actions: LiveRowActions,
    cellAlpha: Float,
    externalFocus: FocusRequester?
) {
    val channel = group.primary
    val ownFocus = remember { FocusRequester() }
    val channelFocus = externalFocus ?: ownFocus
    val programState = rememberLazyListState()
    var programsFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(anotherRowActive) {
        if (anotherRowActive && isTv) programState.scrollToItem(0)
    }
    // TV: Back leaves the programs for the channel before leaving the list
    BackHandler(enabled = isTv && programsFocused) { runCatching { channelFocus.requestFocus() } }

    Row(
        horizontalArrangement = Arrangement.spacedBy(CellGap),
        modifier = Modifier
            .fillMaxWidth()
            .height(RowHeight)
    ) {
        FocusableCard(
            onClick = { actions.onPlay(channel) },
            onLongClick = { actions.onOptions(group, null) },
            shape = CellShape,
            containerColor = ChannelColor.copy(alpha = cellAlpha),
            zoomOnFocus = false,
            onFocused = {
                onFocused()
                actions.onFocus(group, null)
                scope.launch {
                    // A frame later: removing the program that just lost the cursor in the same
                    // pass as the focus change sends the cursor to the first row
                    withFrameNanos { }
                    programState.scrollToItem(0)
                }
            },
            modifier = Modifier
                .width(channelWidth)
                .fillMaxHeight()
                .focusRequester(channelFocus)
                .then(
                    if (!isTv) Modifier else Modifier.onPreviewKeyEvent { event ->
                        if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) actions.onLeaveLeft()
                        true
                    }
                )
        ) {
            ChannelCell(group, isFavorite, isLocked)
        }

        LazyRow(
            state = programState,
            horizontalArrangement = Arrangement.spacedBy(CellGap),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { programsFocused = it.hasFocus }
        ) {
            val count = maxOf(1, programs.size)
            // Keyed by position: when a program ends the next one moves under the cursor
            items(count) { index ->
                val program = programs.getOrNull(index)
                if (program != null && index >= programs.size - 3) {
                    LaunchedEffect(programs.size) { onNearEnd() }
                }
                val isFirstUpcoming = program != null && program.startEpochMs > nowMs &&
                    (index == 0 || programs[index - 1].startEpochMs <= nowMs)

                FocusableCard(
                    onClick = {
                        if (program == null || program.startEpochMs <= nowMs) actions.onPlay(channel)
                        else actions.onRemind(channel, program)
                    },
                    onLongClick = { actions.onOptions(group, program) },
                    onFocused = {
                        onFocused()
                        actions.onFocus(group, program)
                    },
                    shape = CellShape,
                    containerColor = (if (program != null && program.startEpochMs <= nowMs) OnAirColor else LaterColor)
                        .copy(alpha = cellAlpha),
                    zoomOnFocus = false,
                    modifier = Modifier
                        .width(programWidth)
                        .fillMaxHeight()
                        .then(
                            // Right on the last program must not jump to another row
                            if (isTv && index == count - 1) {
                                Modifier.focusProperties { right = FocusRequester.Cancel }
                            } else Modifier
                        )
                ) {
                    if (program == null) {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(horizontal = 10.dp)
                        )
                    } else {
                        ProgramCell(
                            program = program,
                            label = liveProgramLabel(program, isFirstUpcoming, nowMs),
                            isReminded = (channel.streamId to program.startEpochMs) in reminderKeys,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelCell(group: GroupedChannel, isFavorite: Boolean, isLocked: Boolean) {
    val context = LocalContext.current
    val channel = group.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SintoniaColors.SurfaceHighlight)
        ) {
            if (channel.logoUrl.isNotBlank()) {
                val request = remember(channel.logoUrl) { SintoniaImages.logo(context, channel.logoUrl) }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            } else {
                Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = SintoniaColors.TextMuted)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (group.variants.size > 1) {
                        "${channel.channelNumber} · ${group.variants.first().qualityLabel} +${group.variants.size - 1}"
                    } else channel.channelNumber.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = SintoniaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isFavorite) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = "Favorito",
                        tint = SintoniaColors.LiveRed,
                        modifier = Modifier.size(12.dp)
                    )
                }
                if (isLocked) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Bloqueado",
                        tint = SintoniaColors.Warning,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgramCell(program: ProgramEntity, label: String, isReminded: Boolean, nowMs: Long) {
    val isNow = program.startEpochMs <= nowMs
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isEndingSoon(program, nowMs) -> SintoniaColors.Warning
                        isNow -> Color.White
                        else -> SintoniaColors.TextSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isReminded) {
                    Icon(
                        Icons.Rounded.NotificationsActive,
                        contentDescription = "Lembrete agendado",
                        tint = SintoniaColors.Success,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Text(
                text = program.title,
                style = MaterialTheme.typography.bodyMedium,
                color = SintoniaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isNow) {
            // Full width track, so how close the program is to the end shows at a glance
            val duration = (program.endEpochMs - program.startEpochMs).coerceAtLeast(1L)
            val elapsed = ((nowMs - program.startEpochMs).toFloat() / duration).coerceIn(0f, 1f)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(SintoniaColors.SurfaceHighlight)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(elapsed)
                        .fillMaxHeight()
                        .background(if (isEndingSoon(program, nowMs)) SintoniaColors.Warning else Color.White)
                )
            }
        }
    }
}
