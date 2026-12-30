package com.sintonia.iptv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlin.random.Random

/**
 * Remembers where the D-pad cursor was on one TV screen, so it comes back to the same item after
 * the sidebar, another tab, a detail page or the player.
 */
class TvFocusMemory {
    private val requesters = HashMap<Long, FocusRequester>()

    /** Most recently focused first. Dialog buttons leave the screen again, so keep a few. */
    private val recent = ArrayDeque<Long>()

    /** Grows on every focus gain; lets a delayed restore notice the user already moved. */
    var focusCount = 0
        private set

    val hasHistory: Boolean
        get() = recent.isNotEmpty()

    fun register(id: Long, requester: FocusRequester) {
        requesters[id] = requester
    }

    fun unregister(id: Long, requester: FocusRequester) {
        if (requesters[id] === requester) requesters.remove(id)
    }

    fun onFocused(id: Long) {
        focusCount++
        recent.remove(id)
        recent.addFirst(id)
        while (recent.size > MAX_RECENT) recent.removeLast()
    }

    /** The last focused item that is still on screen (or only the very last one with [newestOnly]). */
    fun candidate(newestOnly: Boolean = false): FocusRequester? =
        if (newestOnly) recent.firstOrNull()?.let(requesters::get)
        else recent.firstNotNullOfOrNull(requesters::get)

    fun restore(newestOnly: Boolean = false): Boolean {
        val requester = candidate(newestOnly) ?: return false
        return runCatching { requester.requestFocus() }.isSuccess
    }

    private companion object {
        const val MAX_RECENT = 12
    }
}

/** Null outside TV top-level screens, where [rememberTvFocus] does nothing. */
val LocalTvFocusMemory = staticCompositionLocalOf<TvFocusMemory?> { null }

/** Must come before `focusable()` / `clickable()` in the modifier chain. */
@Composable
fun Modifier.rememberTvFocus(): Modifier {
    val memory = LocalTvFocusMemory.current ?: return this
    // Saveable, so lazy list items keep their identity across scrolling and tab switches.
    val id = rememberSaveable { Random.nextLong() }
    val requester = remember { FocusRequester() }
    DisposableEffect(memory, id) {
        memory.register(id, requester)
        onDispose { memory.unregister(id, requester) }
    }
    return this
        .focusRequester(requester)
        .onFocusChanged { if (it.hasFocus) memory.onFocused(id) }
}
