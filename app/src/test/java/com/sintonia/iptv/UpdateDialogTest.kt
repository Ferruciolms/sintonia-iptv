package com.sintonia.iptv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import com.sintonia.iptv.data.remote.update.AppUpdateInfo
import com.sintonia.iptv.ui.components.UpdateDialog
import com.sintonia.iptv.ui.theme.SintoniaTheme
import com.sintonia.iptv.update.AppUpdatePhase
import com.sintonia.iptv.update.AppUpdateUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun checkActions(tv: Boolean) {
        val info = AppUpdateInfo("v2", "2", "Nova versão", "Notas da versão. ".repeat(40),
            "test.apk", "https://example.org/test.apk", 1234L)
        var started = false
        var dismissed = false
        compose.setContent {
            SintoniaTheme(isTv = tv) {
                UpdateDialog(
                    state = AppUpdateUiState(AppUpdatePhase.Available(info), info, dialogVisible = true),
                    onStartDownload = { started = true },
                    onCancelDownload = {}, onSkipVersion = {}, onDismiss = { dismissed = true },
                    onRecheckPermission = {}
                )
            }
        }
        val download = compose.onNodeWithText("Atualizar agora")
        if (tv) {
            download.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        } else {
            download.performScrollTo().assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertTrue(started) }
        compose.onNodeWithText("Depois").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port")
    fun portrait() = checkActions(false)

    @Test @Config(qualifiers = "w740dp-h360dp-land")
    fun landscape() = checkActions(false)

    @Test @Config(qualifiers = "w960dp-h540dp-land-television")
    fun television() = checkActions(true)
}
