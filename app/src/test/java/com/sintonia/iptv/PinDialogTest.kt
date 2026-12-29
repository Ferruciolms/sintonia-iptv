package com.sintonia.iptv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import com.sintonia.iptv.ui.components.PinDialog
import com.sintonia.iptv.ui.theme.SintoniaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PinDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun show(tv: Boolean, onPin: (String) -> Unit) {
        compose.setContent {
            SintoniaTheme(isTv = tv) {
                PinDialog("Controle parental", onPinEntered = onPin, onDismiss = {})
            }
        }
    }

    private fun touchKeypad() {
        var pin = ""
        show(false) { pin = it }
        for (digit in "1905") {
            compose.onNodeWithText(digit.toString()).performScrollTo().assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertEquals("1905", pin) }
        compose.onNodeWithText("Cancelar").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port")
    fun portraitTouch() = touchKeypad()

    @Test @Config(qualifiers = "w740dp-h360dp-land")
    fun landscapeTouch() = touchKeypad()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television")
    fun televisionInitialFocusAndDpad() {
        var pin = ""
        show(true) { pin = it }
        compose.onNodeWithText("1").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionCenter)
            pressKey(Key.DirectionRight)
        }
        compose.onNodeWithText("2").assertIsFocused().performKeyInput {
            repeat(3) { pressKey(Key.DirectionCenter) }
        }
        compose.runOnIdle { assertEquals("1222", pin) }
    }
}
