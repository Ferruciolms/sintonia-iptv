package com.sintonia.iptv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.sintonia.iptv.ui.theme.LocalIsTv
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sintonia.iptv.ui.theme.SintoniaColors

@Composable
fun VerifyPinDialog(
    verify: suspend (String) -> Boolean,
    onVerified: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    PinDialog(
        title = "Controle parental",
        subtitle = "Digite o PIN atual para continuar",
        errorMessage = error,
        onPinEntered = { pin ->
            if (!checking) {
                checking = true
                scope.launch {
                    if (verify(pin)) onVerified() else error = "PIN incorreto."
                    checking = false
                }
            }
        },
        onDismiss = onDismiss
    )
}

@Composable
fun PinDialog(
    title: String,
    subtitle: String = "Digite o PIN de 4 dígitos",
    errorMessage: String? = null,
    onPinEntered: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var digits by remember { mutableStateOf("") }

    fun pushDigit(d: String) {
        if (digits.length >= 4) return
        val next = digits + d
        digits = next
        if (next.length == 4) {
            onPinEntered(next)
            digits = ""
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        BackHandler(onBack = onDismiss)
        val firstKey = remember { FocusRequester() }
        if (LocalIsTv.current) {
            LaunchedEffect(Unit) { firstKey.requestFocus() }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .width(320.dp)
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextSecondary)

                // 4 PIN dots
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for (i in 0 until 4) {
                        val filled = i < digits.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(if (filled) Color.White else SintoniaColors.SurfaceHighlight)
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.LiveRed)
                }

                Spacer(Modifier.height(4.dp))

                // TV D-pad & touch friendly keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("C", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { key ->
                                PinKeyButton(
                                    key = key,
                                    modifier = if (key == "1") Modifier.focusRequester(firstKey) else Modifier,
                                    onClick = {
                                        when (key) {
                                            "C" -> digits = ""
                                            "DEL" -> if (digits.isNotEmpty()) digits = digits.dropLast(1)
                                            else -> pushDigit(key)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = SintoniaColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(key: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bg = if (focused) Color.White else SintoniaColors.SurfaceElevated
    val fg = if (focused) Color.Black else Color.White

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 74.dp, height = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        if (key == "DEL") {
            Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Apagar", tint = fg, modifier = Modifier.size(20.dp))
        } else {
            Text(key, style = MaterialTheme.typography.titleLarge, color = fg)
        }
    }
}
