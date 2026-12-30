package com.sintonia.iptv.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPlayerKeyDispatcherTest {

    private fun closedLiveState() = PlayerKeyOverlayState(
        controlsVisible = false,
        showGuide = false,
        showTrackDialog = false,
        showSpeedDialog = false,
        showVariantDialog = false,
        isScreenLocked = false,
        hasActiveChannel = true,
        isVod = false
    )

    private fun openControlsLiveState() = closedLiveState().copy(controlsVisible = true)

    private fun closedVodState() = closedLiveState().copy(
        hasActiveChannel = false,
        isVod = true
    )

    @Test
    fun `when menu is closed dpad up and down open playback controls and swallow repeats until KeyUp`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val closed = closedLiveState()
        val opened = openControlsLiveState()
        assertFalse(closed.isMenuOpen)

        // DPAD_UP opens playback controls (Pause / Back interface)
        assertEquals(
            PlayerKeyAction.OpenControlsFocusPlayback,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = closed)
        )
        // Repeat & KeyUp of the opening press are swallowed so focus does not jump immediately
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = true, isKeyUp = false, repeatCount = 1, state = opened)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = opened)
        )
        // Next DPAD_UP while menu is open passes through to navigate to Back button
        assertEquals(
            PlayerKeyAction.PassThrough,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = opened)
        )

        // DPAD_DOWN from closed state also opens playback controls
        assertEquals(
            PlayerKeyAction.OpenControlsFocusPlayback,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = closed)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = opened)
        )
    }

    @Test
    fun `when menu is closed dpad left and right zap live channel directly`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val state = closedLiveState()

        assertEquals(
            PlayerKeyAction.ZapChannel(-1),
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = state)
        )
        assertEquals(
            PlayerKeyAction.ZapChannel(1),
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = state)
        )
    }

    @Test
    fun `when menu is closed first OK opens menu and swallows repeats and matching KeyUp without clicking`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val closed = closedLiveState()
        val opened = openControlsLiveState()

        // 1st tap KeyDown -> opens menu only (no pause, no secondary action)
        assertEquals(
            PlayerKeyAction.OpenMenuAndFocusFirst,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = closed)
        )
        // Auto-repeat while still holding OK after menu opened -> swallowed
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = true, isKeyUp = false, repeatCount = 1, state = opened)
        )
        // KeyUp of that same 1st tap -> swallowed so newly focused item does not receive click
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = opened)
        )
        // 2nd tap OK with menu open -> passes through to confirm focused menu option
        assertEquals(
            PlayerKeyAction.PassThrough,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = opened)
        )
        assertEquals(
            PlayerKeyAction.PassThrough,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = opened)
        )
    }

    @Test
    fun `when menu is closed ENTER key opens menu identically to DPAD_CENTER`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val closed = closedLiveState()
        val opened = openControlsLiveState()

        assertEquals(
            PlayerKeyAction.OpenMenuAndFocusFirst,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_ENTER, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = closed)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_ENTER, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = opened)
        )
    }

    @Test
    fun `when menu or guide or dialogs are open dpad and OK pass through for navigation`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val openStates = listOf(
            closedLiveState().copy(controlsVisible = true),
            closedLiveState().copy(showGuide = true),
            closedLiveState().copy(showTrackDialog = true),
            closedLiveState().copy(showSpeedDialog = true),
            closedLiveState().copy(showVariantDialog = true)
        )
        val navKeys = listOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER
        )

        for (st in openStates) {
            assertTrue(st.isMenuOpen)
            for (key in navKeys) {
                assertEquals(
                    "Expected PassThrough for key=$key when state=$st",
                    PlayerKeyAction.PassThrough,
                    dispatcher.onKeyEvent(key, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = st)
                )
            }
        }
    }

    @Test
    fun `when menu is closed on VOD dpad up down open playback controls and left right seek`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val vod = closedVodState()
        val openedVod = vod.copy(controlsVisible = true)

        assertEquals(
            PlayerKeyAction.OpenControlsFocusPlayback,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = vod)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = openedVod)
        )
        assertEquals(
            PlayerKeyAction.OpenControlsFocusPlayback,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = vod)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isKeyDown = false, isKeyUp = true, repeatCount = 0, state = openedVod)
        )
        assertEquals(
            PlayerKeyAction.SeekVod(-10_000L),
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = vod)
        )
        assertEquals(
            PlayerKeyAction.SeekVod(10_000L),
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = vod)
        )
    }

    @Test
    fun `confirm KeyUp suppression clears if another key is pressed before KeyUp`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val closed = closedLiveState()
        val opened = openControlsLiveState()

        assertEquals(
            PlayerKeyAction.OpenMenuAndFocusFirst,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = closed)
        )
        // Simulate dropped KeyUp followed by D-pad navigation
        assertEquals(
            PlayerKeyAction.PassThrough,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = opened)
        )
        // Subsequent OK must now pass through cleanly
        assertEquals(
            PlayerKeyAction.PassThrough,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = opened)
        )
    }

    @Test
    fun `back key always produces HandleBack and locked screen blocks other keys`() {
        val dispatcher = TvPlayerKeyDispatcher()
        val locked = closedLiveState().copy(isScreenLocked = true)

        assertEquals(
            PlayerKeyAction.HandleBack,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_BACK, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = locked)
        )
        assertEquals(
            PlayerKeyAction.ConsumeOnly,
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isKeyDown = true, isKeyUp = false, repeatCount = 0, state = locked)
        )
    }

    @Test
    fun `menu button shows and hides the guide once per press`() {
        val dispatcher = TvPlayerKeyDispatcher()
        fun press(state: PlayerKeyOverlayState, repeat: Int = 0, up: Boolean = false) =
            dispatcher.onKeyEvent(KeyEvent.KEYCODE_MENU, isKeyDown = !up, isKeyUp = up, repeatCount = repeat, state = state)

        assertEquals(PlayerKeyAction.ToggleGuide, press(closedLiveState()))
        assertEquals(PlayerKeyAction.ConsumeOnly, press(closedLiveState(), repeat = 1))
        assertEquals(PlayerKeyAction.ConsumeOnly, press(closedLiveState(), up = true))
        assertEquals(PlayerKeyAction.ToggleGuide, press(closedLiveState().copy(showGuide = true)))
        press(closedLiveState(), up = true)
        // Movies and episodes have no guide
        assertEquals(PlayerKeyAction.PassThrough, press(closedVodState()))
    }

    @Test
    fun `vod seek scrubber accelerates on hold and clamps to valid bounds`() {
        val twoHoursMs = 7_200_000L
        assertEquals(10_000L, VodSeekScrubber.stepMs(twoHoursMs, repeatCount = 0))
        assertEquals(10_000L, VodSeekScrubber.stepMs(twoHoursMs, repeatCount = 3))
        assertEquals(30_000L, VodSeekScrubber.stepMs(twoHoursMs, repeatCount = 4))
        assertEquals(60_000L, VodSeekScrubber.stepMs(twoHoursMs, repeatCount = 11))

        // Forward and backward stepping + clamping
        assertEquals(70_000L, VodSeekScrubber.nextPositionMs(60_000L, twoHoursMs, direction = 1, repeatCount = 0))
        assertEquals(30_000L, VodSeekScrubber.nextPositionMs(60_000L, twoHoursMs, direction = -1, repeatCount = 5))
        assertEquals(0L, VodSeekScrubber.nextPositionMs(5_000L, twoHoursMs, direction = -1, repeatCount = 0))
        assertEquals(twoHoursMs, VodSeekScrubber.nextPositionMs(twoHoursMs - 2_000L, twoHoursMs, direction = 1, repeatCount = 0))

        // Short clips (< 60s) use finer 5s steps on tap
        assertEquals(5_000L, VodSeekScrubber.stepMs(45_000L, repeatCount = 0))
        assertEquals(10_000L, VodSeekScrubber.stepMs(45_000L, repeatCount = 4))
    }
}
