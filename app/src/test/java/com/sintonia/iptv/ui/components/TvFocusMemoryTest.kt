package com.sintonia.iptv.ui.components

import androidx.compose.ui.focus.FocusRequester
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TvFocusMemoryTest {

    @Test
    fun `cursor returns to the last focused item`() {
        val memory = TvFocusMemory()
        val first = FocusRequester()
        val second = FocusRequester()
        memory.register(1L, first)
        memory.register(2L, second)

        memory.onFocused(2L)
        memory.onFocused(1L)

        assertSame(first, memory.candidate())
    }

    @Test
    fun `item that left the screen falls back to the previous one`() {
        val memory = TvFocusMemory()
        val card = FocusRequester()
        val dialogButton = FocusRequester()
        memory.register(1L, card)
        memory.register(2L, dialogButton)
        memory.onFocused(1L)
        memory.onFocused(2L)

        memory.unregister(2L, dialogButton)

        assertNull(memory.candidate(newestOnly = true))
        assertSame(card, memory.candidate())
    }
}
