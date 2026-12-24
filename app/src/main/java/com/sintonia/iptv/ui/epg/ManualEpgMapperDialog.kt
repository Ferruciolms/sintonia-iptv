package com.sintonia.iptv.ui.epg

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.sintonia.iptv.ui.components.SintoniaTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.ui.components.TvSelectableDialogRow
import com.sintonia.iptv.ui.theme.SintoniaColors

@Composable
fun ManualEpgMapperDialog(
    channel: ChannelEntity,
    availableEpgIds: List<String>,
    onSelectEpgId: (String) -> Unit,
    onClearMapping: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, availableEpgIds) {
        if (query.isBlank()) availableEpgIds.take(60)
        else availableEpgIds.filter { it.contains(query.trim(), ignoreCase = true) }.take(60)
    }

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
                    .padding(20.dp)
            ) {
                Text("Vincular EPG manualmente", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    text = "${channel.name} (atual: ${channel.epgChannelId.ifBlank { "nenhum" }})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SintoniaColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                SintoniaTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Filtrar ID do guia XMLTV") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = "Nenhum ID de guia importado encontrado. Sincronize o EPG primeiro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SintoniaColors.TextMuted
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(filtered, key = { it }) { epgId ->
                            TvSelectableDialogRow(
                                label = epgId,
                                selected = epgId == channel.epgChannelId,
                                onClick = { onSelectEpgId(epgId) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onClearMapping) {
                        Text("Limpar vínculo", color = SintoniaColors.LiveRed)
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Fechar", color = SintoniaColors.TextSecondary)
                    }
                }
            }
        }
    }
}
