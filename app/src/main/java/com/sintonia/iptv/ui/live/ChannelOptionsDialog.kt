package com.sintonia.iptv.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.dpadPress
import com.sintonia.iptv.ui.theme.SintoniaColors
import kotlinx.coroutines.delay

internal class ChannelOption(
    val label: String,
    val icon: ImageVector,
    val iconTint: Color = Color.White,
    val onSelect: () -> Unit
)

/** What holding OK (or a long touch) on a channel row offers. */
@Composable
internal fun ChannelOptionsDialog(
    title: String,
    subtitle: String?,
    options: List<ChannelOption>,
    onDismiss: () -> Unit,
    description: String? = null
) {
    val firstOption = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60L)
        runCatching { firstOption.requestFocus() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border),
            modifier = Modifier.widthIn(max = 360.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = SintoniaColors.TextPrimary,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                options.forEachIndexed { index, option ->
                    val select = {
                        onDismiss()
                        option.onSelect()
                    }
                    TvSecondaryButton(
                        label = option.label,
                        icon = option.icon,
                        iconTint = option.iconTint,
                        onClick = select,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstOption) else Modifier)
                            // The release of the held OK must not select the first option
                            .dpadPress(select)
                    )
                }
            }
        }
    }
}
