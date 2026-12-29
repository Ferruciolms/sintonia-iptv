package com.sintonia.iptv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.domain.catalog.ChannelVariantGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirstFrameWatchdogTest {
    @get:Rule val compose = createComposeRule()

    private fun missingVideoFormatStillTriggersFallback() {
        val channels = listOf("Teste 4K", "Teste FHD HEVC", "Teste HD").mapIndexed { i, name ->
            ChannelEntity(1L, i + 1L, i + 1, name, "", "tv", "", "teste", false, 0)
        }
        val variants = ChannelVariantGrouper.findGroupForChannel(channels, 1L)!!.variants
        val switched = mutableListOf<Long>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FirstFrameWatchdog(Player.STATE_READY, true, videoFormat = { null }) { w, h, mime ->
                assertEquals(0, w)
                assertEquals(0, h)
                assertNull(mime)
                val next = StreamResiliencePolicy.selectBestCompatibleVariant(variants, setOf(1L), 1L)
                switched.add(requireNotNull(next).channel.streamId)
            }
        }
        compose.mainClock.advanceTimeBy(4_400)
        compose.runOnIdle { assertEquals(emptyList<Long>(), switched) }
        compose.mainClock.advanceTimeBy(200)
        compose.runOnIdle { assertEquals(listOf(3L), switched) }
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port")
    fun portrait() = missingVideoFormatStillTriggersFallback()

    @Test @Config(qualifiers = "w740dp-h360dp-land")
    fun landscape() = missingVideoFormatStillTriggersFallback()

    @Test @Config(qualifiers = "w960dp-h540dp-land-television")
    fun television() = missingVideoFormatStillTriggersFallback()

    @Test
    fun changingSourceThenRenderingCancelsBothTimers() {
        var source by mutableStateOf("4K")
        var rendered by mutableStateOf(false)
        var failures = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            if (!rendered) key(source) {
                FirstFrameWatchdog(Player.STATE_READY, true, { null }) { _, _, _ -> failures++ }
            }
        }
        compose.mainClock.advanceTimeBy(3_000)
        // Deliver the state change and recompose before jumping the paused test clock.
        compose.runOnIdle {
            source = "HD"
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(3_000)
        compose.runOnIdle {
            assertEquals(0, failures)
            rendered = true
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(5_000)
        compose.runOnIdle { assertEquals(0, failures) }
    }

    @Test
    fun stalledStartupSwitchesOnlyWhenThereAreLiveAlternatives() {
        val timeouts = mutableListOf<Boolean>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            for (hasAlternatives in listOf(true, false)) {
                FirstFrameWatchdog(Player.STATE_BUFFERING, hasAlternatives, { null }) { _, _, _ ->
                    timeouts.add(hasAlternatives)
                }
            }
        }
        compose.mainClock.advanceTimeBy(14_900)
        compose.runOnIdle { assertEquals(0, timeouts.size) }
        compose.mainClock.advanceTimeBy(200)
        compose.runOnIdle { assertEquals(listOf(true), timeouts) }
    }
}
