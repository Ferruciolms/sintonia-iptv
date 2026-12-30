package com.sintonia.iptv.player

import android.view.KeyEvent

/**
 * Snapshot of overlay/menu visibility and playback context used to dispatch TV remote D-pad events.
 */
data class PlayerKeyOverlayState(
    val controlsVisible: Boolean,
    val showGuide: Boolean,
    val showTrackDialog: Boolean,
    val showSpeedDialog: Boolean,
    val showVariantDialog: Boolean,
    val isScreenLocked: Boolean,
    val hasActiveChannel: Boolean,
    val isVod: Boolean
) {
    /**
     * True whenever any interactive player menu, guide, or option dialog is open.
     */
    val isMenuOpen: Boolean
        get() = controlsVisible || showGuide || showTrackDialog || showSpeedDialog || showVariantDialog
}

/**
 * Action decided by [TvPlayerKeyDispatcher] for an incoming [KeyEvent].
 */
sealed interface PlayerKeyAction {
    /** Do not consume; let Compose focus system navigate or confirm the currently focused menu item. */
    data object PassThrough : PlayerKeyAction

    /** Consume the event without performing any playback or menu side effect. */
    data object ConsumeOnly : PlayerKeyAction

    /** Zap directly to previous (-1) or next (+1) live channel without opening the player menu. */
    data class ZapChannel(val delta: Int) : PlayerKeyAction

    /** Seek VOD content when D-pad Left/Right is pressed without an active live channel. */
    data class SeekVod(val deltaMs: Long) : PlayerKeyAction

    /** Open the player controls/options menu and focus its first option item without pausing video. */
    data object OpenMenuAndFocusFirst : PlayerKeyAction

    /** Open the player controls overlay focused on Play/Pause so user can pause or go back. */
    data object OpenControlsFocusPlayback : PlayerKeyAction

    /** Dedicated hardware media play/pause key. */
    data object ToggleMediaPlayPause : PlayerKeyAction

    /** The remote's menu or guide button: show or hide the guide over the video. */
    data object ToggleGuide : PlayerKeyAction

    /** Numeric keypad direct channel entry (0..9). */
    data class NumberDigit(val digit: Int) : PlayerKeyAction

    /** Dismiss the top-most overlay layer, or exit the player when no overlay is open. */
    data object HandleBack : PlayerKeyAction
}

/**
 * Stateful Android TV remote / D-pad dispatcher for [PlayerScreen].
 *
 * Rules:
 * - Always checks [PlayerKeyOverlayState.isMenuOpen] before dispatching D-pad events.
 * - When `!isMenuOpen`:
 *   - `DPAD_UP` / `DPAD_DOWN` -> opens the player controls overlay focused on Play/Pause
 *     so the user can immediately pause/resume or navigate up to Back / down to seekbar & options;
 *     suppresses repeats and the matching `KeyUp` so focus does not jump on the opening press.
 *   - `DPAD_LEFT` / `DPAD_RIGHT` -> previous/next live channel directly without opening menu (or VOD seek).
 *   - `DPAD_CENTER` / `ENTER` (1st press) -> exclusively opens the player menu & focuses its first item;
 *     suppresses repeats and the matching `KeyUp` so the newly focused item is never accidentally clicked
 *     and playback is never paused.
 * - When `isMenuOpen`:
 *   - D-pad directions and subsequent `OK` presses pass through to navigate and confirm options inside
 *     the open menu, guide, or dialog.
 */
class TvPlayerKeyDispatcher {

    private var suppressedKeyCodeUntilKeyUp: Int? = null

    fun onKeyEvent(
        keyCode: Int,
        isKeyDown: Boolean,
        isKeyUp: Boolean,
        repeatCount: Int,
        state: PlayerKeyOverlayState
    ): PlayerKeyAction {
        val suppressedKey = suppressedKeyCodeUntilKeyUp
        if (suppressedKey != null) {
            val matchesSuppressed = if (isConfirmKey(suppressedKey)) {
                isConfirmKey(keyCode)
            } else {
                keyCode == suppressedKey
            }
            if (matchesSuppressed) {
                if (isKeyUp) {
                    suppressedKeyCodeUntilKeyUp = null
                }
                return PlayerKeyAction.ConsumeOnly
            }
            if (isKeyDown) {
                // Another key was pressed (e.g. KeyUp was dropped by window focus change); clear latch.
                suppressedKeyCodeUntilKeyUp = null
            }
        }

        if (!isKeyDown) {
            return PlayerKeyAction.PassThrough
        }

        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return PlayerKeyAction.HandleBack
        }

        if (state.isScreenLocked) {
            return PlayerKeyAction.ConsumeOnly
        }

        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_GUIDE) {
            if (!state.hasActiveChannel) return PlayerKeyAction.PassThrough
            if (repeatCount > 0) return PlayerKeyAction.ConsumeOnly
            suppressedKeyCodeUntilKeyUp = keyCode
            return PlayerKeyAction.ToggleGuide
        }

        // Dedicated hardware media & channel keys
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> return PlayerKeyAction.ToggleMediaPlayPause
            KeyEvent.KEYCODE_CHANNEL_UP -> {
                return if (!state.showGuide && state.hasActiveChannel) {
                    PlayerKeyAction.ZapChannel(1)
                } else {
                    PlayerKeyAction.PassThrough
                }
            }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                return if (!state.showGuide && state.hasActiveChannel) {
                    PlayerKeyAction.ZapChannel(-1)
                } else {
                    PlayerKeyAction.PassThrough
                }
            }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                return PlayerKeyAction.NumberDigit(keyCode - KeyEvent.KEYCODE_0)
            }
        }

        // Check overlay/menu state before dispatching D-pad & OK events
        if (state.isMenuOpen) {
            return PlayerKeyAction.PassThrough
        }

        // !isMenuOpen: fullscreen playback D-pad mapping
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (repeatCount == 0) {
                    suppressedKeyCodeUntilKeyUp = keyCode
                    PlayerKeyAction.OpenControlsFocusPlayback
                } else {
                    PlayerKeyAction.ConsumeOnly
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> when {
                state.hasActiveChannel -> PlayerKeyAction.ZapChannel(-1)
                state.isVod -> PlayerKeyAction.SeekVod(-10_000L)
                else -> PlayerKeyAction.ConsumeOnly
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                state.hasActiveChannel -> PlayerKeyAction.ZapChannel(1)
                state.isVod -> PlayerKeyAction.SeekVod(10_000L)
                else -> PlayerKeyAction.ConsumeOnly
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (repeatCount == 0) {
                    suppressedKeyCodeUntilKeyUp = keyCode
                    PlayerKeyAction.OpenMenuAndFocusFirst
                } else {
                    PlayerKeyAction.ConsumeOnly
                }
            }
            else -> PlayerKeyAction.PassThrough
        }
    }

    fun reset() {
        suppressedKeyCodeUntilKeyUp = null
    }

    private fun isConfirmKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
}

/**
 * Pure seek-stepping helpers for D-pad scrubbing on the VOD progress bar.
 * Short taps move in fine 10s steps (5s on clips < 1 min); holding Left/Right accelerates smoothly.
 */
object VodSeekScrubber {
    fun stepMs(durationMs: Long, repeatCount: Int): Long {
        if (durationMs in 1L..59_999L) {
            return if (repeatCount <= 3) 5_000L else 10_000L
        }
        return when {
            repeatCount <= 3 -> 10_000L
            repeatCount <= 10 -> 30_000L
            else -> 60_000L
        }
    }

    fun nextPositionMs(
        currentMs: Long,
        durationMs: Long,
        direction: Int,
        repeatCount: Int
    ): Long {
        val maxMs = durationMs.coerceAtLeast(0L)
        val step = stepMs(maxMs, repeatCount)
        return (currentMs + direction * step).coerceIn(0L, maxMs)
    }
}

