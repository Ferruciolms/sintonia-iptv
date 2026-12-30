package com.sintonia.iptv.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sintonia.iptv.data.local.EpgReminderEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.ui.components.Formatters
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.delay

/** Makes [LiveScreen] a translucent guide over the video that is playing. */
class PlayerGuide(
    val channelId: Long,
    val categoryId: String?,
    val onClose: () -> Unit
)

/** What the cursor is on; the program is null on the channel cell. */
internal data class GuideFocus(val group: GroupedChannel, val program: ProgramEntity?)

/** Details of what the cursor is on, over the part of the video left visible. */
@Composable
internal fun GuideHeader(
    focus: () -> GuideFocus?,
    guides: ChannelGuideCache,
    isLocked: (GroupedChannel) -> Boolean,
    nowMs: Long,
    reminderCount: Int,
    isTv: Boolean,
    onShowReminders: () -> Unit,
    onClose: () -> Unit
) {
    // Read here so moving the cursor only redraws the header, not the grid
    val target = focus()
    val locked = target != null && isLocked(target.group)
    val program = if (target == null || locked) null else {
        target.program ?: guides.guide(target.group.primary.epgChannelId)?.programs?.firstOrNull { it.endEpochMs > nowMs }
    }
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            // Fixed, so the grid does not move when a description is longer
            .height(if (isTv) 116.dp else 132.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            if (target != null) {
                Text(
                    text = if (program == null) target.group.displayName else {
                        "${target.group.displayName} · ${Formatters.formatTime(program.startEpochMs)} – " +
                            Formatters.formatTime(program.endEpochMs)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = SintoniaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (program != null) {
                Text(
                    text = program.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = program.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SintoniaColors.TextPrimary,
                    maxLines = if (isTv) 2 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        TvSecondaryButton(
            label = when {
                reminderCount == 0 -> if (isTv) "Lembretes" else ""
                isTv -> "Lembretes ($reminderCount)"
                else -> "$reminderCount"
            },
            icon = Icons.Rounded.NotificationsActive,
            onClick = onShowReminders
        )
        if (!isTv) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Fechar guia", tint = Color.White)
            }
        }
    }
}

@Composable
private fun GuideDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2)
                content()
            }
        }
    }
}

@Composable
internal fun RemindersDialog(
    reminders: List<EpgReminderEntity>,
    onWatch: (channelId: Long) -> Unit,
    onCancel: (reminderId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val close = remember { FocusRequester() }
    LaunchedEffect(reminders.size) {
        delay(60L)
        runCatching { close.requestFocus() }
    }
    GuideDialog("Lembretes agendados", onDismiss) {
        if (reminders.isEmpty()) {
            Text("Nenhum lembrete futuro agendado.", color = SintoniaColors.TextSecondary)
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.heightIn(max = 260.dp)
            ) {
                items(reminders, key = { it.id }) { reminder ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = reminder.programTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${reminder.channelName} · ${Formatters.formatTime(reminder.startEpochMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SintoniaColors.TextSecondary
                        )
                        Row {
                            TvSecondaryButton(
                                label = "Assistir",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { onWatch(reminder.channelStreamId) }
                            )
                            Spacer(Modifier.width(8.dp))
                            TvSecondaryButton(
                                label = "Cancelar",
                                icon = Icons.Rounded.Delete,
                                iconTint = SintoniaColors.LiveRed,
                                onClick = { onCancel(reminder.id) }
                            )
                        }
                    }
                }
            }
        }
        TvSecondaryButton(
            label = "Fechar",
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(close)
        )
    }
}

/** Programs already aired on a channel with catch-up, newest first. Null while loading. */
@Composable
internal fun PastProgramsDialog(
    channelName: String,
    programs: List<ProgramEntity>?,
    nowMs: Long,
    onReplay: (ProgramEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(programs == null) {
        if (!programs.isNullOrEmpty()) {
            delay(60L)
            runCatching { first.requestFocus() }
        }
    }
    GuideDialog("Programas anteriores · $channelName", onDismiss) {
        when {
            programs == null -> Text("Carregando…", color = SintoniaColors.TextSecondary)
            programs.isEmpty() -> Text(
                "O guia não tem programas anteriores deste canal.",
                color = SintoniaColors.TextSecondary
            )
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.heightIn(max = 340.dp)
            ) {
                itemsIndexed(programs, key = { _, it -> it.startEpochMs }) { index, program ->
                    TvSecondaryButton(
                        label = "${pastProgramTime(program, nowMs)} · ${program.title}",
                        icon = Icons.Rounded.Replay,
                        onClick = { onReplay(program) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                    )
                }
            }
        }
    }
}
