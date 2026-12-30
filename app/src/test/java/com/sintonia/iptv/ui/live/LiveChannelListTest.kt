package com.sintonia.iptv.ui.live

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.domain.catalog.GroupedChannel
import com.sintonia.iptv.ui.components.LocalTvFocusMemory
import com.sintonia.iptv.ui.components.TvFocusMemory
import com.sintonia.iptv.ui.components.TvSecondaryButton
import com.sintonia.iptv.ui.components.dpadPress
import com.sintonia.iptv.ui.theme.SintoniaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LiveChannelListTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_800_000_000_000L
    private val events = mutableListOf<String>()

    private fun channel(id: Long) = ChannelEntity(
        providerId = 1, streamId = id, channelNumber = id.toInt(), name = "Canal $id", logoUrl = "",
        categoryId = "1", epgChannelId = if (id == 3L) "" else "epg$id", normalizedName = "canal $id",
        hasCatchup = false, catchupDays = 0
    )

    /** Programs of 30 minutes, the first one on air. */
    private fun guide(epgId: String, count: Int) = List(count) { index ->
        val start = now - 600_000L + index * 1_800_000L
        ProgramEntity(1, epgId, start, start + 1_800_000L, "$epgId programa $index")
    }

    private val memory = TvFocusMemory()
    private var screenShown by mutableStateOf(true)

    private fun show(isTv: Boolean, programsPerChannel: Int = 30) {
        val cache = ChannelGuideCache(CoroutineScope(Dispatchers.Unconfined), clock = { now }) { id, limit ->
            guide(id, programsPerChannel).take(limit)
        }
        var useKeys: () -> Unit = {}
        compose.setContent {
            val input = LocalInputModeManager.current
            useKeys = { input.requestInputMode(InputMode.Keyboard) }
            val screens = rememberSaveableStateHolder()
            SintoniaTheme(isTv = isTv, isLowPerf = true) {
                if (screenShown) screens.SaveableStateProvider("live") {
                CompositionLocalProvider(LocalTvFocusMemory provides memory) {
                LiveChannelList(
                    groups = (1L..3L).map { GroupedChannel("$it", "Canal $it", channel(it), emptyList()) },
                    guides = cache,
                    favoriteIds = emptySet(),
                    reminderKeys = emptySet(),
                    isLocked = { false },
                    nowMs = now,
                    isTv = isTv,
                    isPortrait = !isTv,
                    listState = rememberLazyListState(),
                    actions = LiveRowActions(
                        onPlay = { events += "play ${it.streamId}" },
                        onRemind = { _, program -> events += "remind ${program.title}" },
                        onOptions = { group, program -> events += "options ${group.displayName} ${program?.title}" },
                        onLeaveLeft = { events += "left" }
                    ),
                    modifier = Modifier.fillMaxSize()
                )
                }
                }
            }
        }
        if (isTv) compose.runOnIdle { useKeys() }
    }

    private fun card(text: String) = compose.onNode(hasText(text) and hasClickAction())

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun hold(key: Key) = compose.onRoot().performKeyInput {
        keyDown(key)
        advanceEventTime(1_200L)
        keyUp(key)
    }

    private fun focus(text: String) {
        card(text).performSemanticsAction(SemanticsActions.RequestFocus)
        card(text).assertIsFocused()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun remoteWalksTheRowToTheRight() {
        show(isTv = true)
        focus("Canal 1")
        press(Key.DirectionRight)
        card("epg1 programa 0").assertIsFocused()
        // Walks past what fits on screen and past the first page of 12 programs
        for (index in 1..17) {
            press(Key.DirectionRight)
            card("epg1 programa $index").assertIsFocused()
        }
        press(Key.DirectionLeft)
        card("epg1 programa 16").assertIsFocused()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun rightStopsAtTheEndOfTheGuide() {
        show(isTv = true, programsPerChannel = 2)
        focus("Canal 1")
        repeat(4) { press(Key.DirectionRight) }
        card("epg1 programa 1").assertIsFocused()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun upAndDownStayInTheSameColumn() {
        show(isTv = true)
        focus("Canal 1")
        press(Key.DirectionDown)
        card("Canal 2").assertIsFocused()
        press(Key.DirectionRight)
        card("epg2 programa 0").assertIsFocused()
        press(Key.DirectionUp)
        card("epg1 programa 0").assertIsFocused()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun backLeavesTheProgramsForTheChannel() {
        show(isTv = true)
        focus("Canal 2")
        repeat(6) { press(Key.DirectionRight) }
        card("epg2 programa 5").assertIsFocused()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        card("Canal 2").assertIsFocused()
        card("epg2 programa 0").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun okPlaysRemindsAndHoldingOpensOptions() {
        show(isTv = true)
        focus("Canal 1")
        press(Key.DirectionCenter)
        hold(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        hold(Key.DirectionCenter)
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "play 1",
                    "options Canal 1 null",
                    "play 1",
                    "remind epg1 programa 1",
                    "options Canal 1 epg1 programa 1"
                ),
                events
            )
        }
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun leftOnTheChannelGoesBackToCategoriesAndNoGuideIsStillSelectable() {
        show(isTv = true)
        focus("Canal 3")
        press(Key.DirectionRight)
        card("Sem programação").assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.runOnIdle { assertEquals(listOf("left"), events) }
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun rowsWithoutTheCursorGoBackToNow() {
        show(isTv = true)
        focus("Canal 1")
        repeat(6) { press(Key.DirectionRight) }
        press(Key.DirectionDown)
        compose.waitForIdle()
        card("epg1 programa 0").assertIsDisplayed()
        // The cursor went to the row below and stayed there
        compose.onNode(hasText("epg2", substring = true) and isFocused()).assertExists()
    }

    @Test @Config(qualifiers = "w680dp-h520dp-land-television")
    fun cursorReturnsToTheSameProgramAfterLeavingTheScreen() {
        show(isTv = true)
        focus("Canal 2")
        repeat(6) { press(Key.DirectionRight) }
        card("epg2 programa 5").assertIsFocused()
        compose.runOnIdle { screenShown = false }
        compose.runOnIdle { screenShown = true }
        compose.runOnIdle { assertTrue(memory.restore(newestOnly = true)) }
        card("epg2 programa 5").assertIsFocused()
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television")
    fun releasingTheHeldOkAfterTheFocusMovedSelectsNothing() {
        val second = FocusRequester()
        var useKeys: () -> Unit = {}
        compose.setContent {
            val input = LocalInputModeManager.current
            useKeys = { input.requestInputMode(InputMode.Keyboard) }
            SintoniaTheme(isTv = true, isLowPerf = true) {
                Column {
                    TvSecondaryButton(
                        label = "canal",
                        onClick = {},
                        modifier = Modifier.dpadPress({ events += "canal" }, { events += "segurou"; second.requestFocus() })
                    )
                    TvSecondaryButton(
                        label = "opção",
                        onClick = {},
                        modifier = Modifier.focusRequester(second).dpadPress({ events += "opção" })
                    )
                }
            }
        }
        compose.runOnIdle { useKeys() }
        card("canal").performSemanticsAction(SemanticsActions.RequestFocus)
        hold(Key.DirectionCenter)
        card("opção").assertIsFocused()
        press(Key.DirectionCenter)
        compose.runOnIdle { assertEquals(listOf("segurou", "opção"), events) }
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land")
    fun optionsDialogRunsTheChosenOptionAndCloses() {
        compose.setContent {
            SintoniaTheme(isTv = false) {
                ChannelOptionsDialog(
                    title = "Canal 1",
                    subtitle = null,
                    options = listOf("Assistir", "Favoritar", "Remover do histórico", "Vincular guia (EPG)")
                        .map { label -> ChannelOption(label, Icons.Rounded.PlayArrow) { events += label } },
                    onDismiss = { events += "fechou" }
                )
            }
        }
        compose.onNodeWithText("Vincular guia (EPG)").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("fechou", "Vincular guia (EPG)"), events) }
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port")
    fun phoneTapAndLongPress() {
        show(isTv = false)
        card("Canal 1").performClick()
        card("epg1 programa 1").performClick()
        card("Canal 2").performSemanticsAction(SemanticsActions.OnLongClick)
        compose.runOnIdle {
            assertEquals(listOf("play 1", "remind epg1 programa 1", "options Canal 2 null"), events)
        }
    }
}
