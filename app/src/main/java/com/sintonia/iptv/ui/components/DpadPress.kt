package com.sintonia.iptv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

private val OkKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

private class PressState {
    var armed = false
    var longFired = false
}

/**
 * Remote control presses: releasing OK runs [onClick] and holding it runs [onLongClick].
 *
 * Only a press that started here counts, so the release left over from the press that opened a
 * dialog does not click whatever got the focus. Must come before `clickable()` in the chain.
 */
@Composable
fun Modifier.dpadPress(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    val press = remember { PressState() }
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    return this
        .onFocusChanged { if (!it.hasFocus) press.armed = false }
        .onPreviewKeyEvent { event ->
            if (event.key !in OkKeys) return@onPreviewKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> if (event.nativeKeyEvent.repeatCount == 0) {
                    press.armed = true
                    press.longFired = false
                } else if (press.armed && !press.longFired) {
                    longClick?.let {
                        press.longFired = true
                        it()
                    }
                }
                KeyEventType.KeyUp -> {
                    val wasShortPress = press.armed && !press.longFired
                    press.armed = false
                    if (wasShortPress) click()
                }
            }
            true
        }
}
