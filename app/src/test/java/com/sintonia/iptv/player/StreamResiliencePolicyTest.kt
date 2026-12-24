package com.sintonia.iptv.player

import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.domain.catalog.ChannelVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamResiliencePolicyTest {

    @Test
    fun `retries with exponential backoff up to max attempts`() {
        val r1 = StreamResiliencePolicy.decideRecovery(0, isLiveXtream = true, autoFallbackEnabled = true, hasTriedFormatFallback = false, currentFormat = "ts")
        assertEquals(RecoveryActionType.RETRY_SAME_STREAM, r1.action)
        assertEquals(1_500L, r1.delayMs)
        assertEquals(1, r1.nextAttempt)

        val r2 = StreamResiliencePolicy.decideRecovery(1, isLiveXtream = true, autoFallbackEnabled = true, hasTriedFormatFallback = false, currentFormat = "ts")
        assertEquals(RecoveryActionType.RETRY_SAME_STREAM, r2.action)
        assertEquals(3_000L, r2.delayMs)
        assertEquals(2, r2.nextAttempt)

        val r3 = StreamResiliencePolicy.decideRecovery(2, isLiveXtream = true, autoFallbackEnabled = true, hasTriedFormatFallback = false, currentFormat = "ts")
        assertEquals(RecoveryActionType.RETRY_SAME_STREAM, r3.action)
        assertEquals(6_000L, r3.delayMs)
        assertEquals(3, r3.nextAttempt)
    }

    @Test
    fun `switches from ts to m3u8 after max retries when fallback enabled`() {
        val decision = StreamResiliencePolicy.decideRecovery(
            attemptSoFar = StreamResiliencePolicy.MAX_RETRIES,
            isLiveXtream = true,
            autoFallbackEnabled = true,
            hasTriedFormatFallback = false,
            currentFormat = "ts"
        )
        assertEquals(RecoveryActionType.SWITCH_FORMAT, decision.action)
        assertEquals("m3u8", decision.nextFormat)
        assertEquals(0, decision.nextAttempt)
    }

    @Test
    fun `gives up after fallback already tried`() {
        val decision = StreamResiliencePolicy.decideRecovery(
            attemptSoFar = StreamResiliencePolicy.MAX_RETRIES,
            isLiveXtream = true,
            autoFallbackEnabled = true,
            hasTriedFormatFallback = true,
            currentFormat = "m3u8"
        )
        assertEquals(RecoveryActionType.GIVE_UP, decision.action)
        assertNull(decision.nextFormat)
    }

    @Test
    fun `computes timeshift window clamped to archive days`() {
        val now = 1_700_000_000_000L
        val req = StreamResiliencePolicy.computeTimeshiftWindow(
            nowEpochMs = now,
            rewindSeconds = 60L,
            programStartMs = now - 15 * 60_000L,
            programEndMs = now + 45 * 60_000L,
            programTitle = "Jornal",
            channelName = "Canal 1",
            catchupDays = 3
        )
        assertEquals(now - 60_000L, req.startEpochMs)
        assertEquals(46, req.durationMinutes)
        assertEquals("Jornal", req.title)
    }

    @Test
    fun `prefers non-4K and non-HEVC variant for low-perf stick fallback`() {
        fun ch(id: Long, name: String) = ChannelEntity(
            providerId = 1L, streamId = id, channelNumber = id.toInt(),
            name = name, logoUrl = "", categoryId = "1", epgChannelId = "",
            normalizedName = name.lowercase(), hasCatchup = false, catchupDays = 0
        )
        val variants = listOf(
            ChannelVariant(ch(1L, "Globo 4K"), "4K", 500),
            ChannelVariant(ch(2L, "Globo FHD H265"), "FHD H265", 420),
            ChannelVariant(ch(3L, "Globo FHD"), "FHD", 400),
            ChannelVariant(ch(4L, "Globo HD"), "HD", 300)
        )
        val chosen = StreamResiliencePolicy.selectBestCompatibleVariant(
            variants = variants,
            failedVariantIds = setOf(1L),
            currentStreamId = 1L
        )
        assertEquals(3L, chosen?.channel?.streamId)
        assertEquals("FHD", chosen?.qualityLabel)
    }

    @Test
    fun `builds clear message for unsupported 4K and HEVC video`() {
        val msg4k = StreamResiliencePolicy.buildUnsupportedVideoMessage(
            videoWidth = 3840,
            videoHeight = 2160,
            mimeType = "video/hevc",
            title = "Virtuosas 4K"
        )
        assertTrue(msg4k.contains("4K"))
        assertTrue(msg4k.contains("3840x2160"))

        val msgHevc = StreamResiliencePolicy.buildUnsupportedVideoMessage(
            videoWidth = 1920,
            videoHeight = 1080,
            mimeType = "video/hevc",
            title = "Canal FHD H265"
        )
        assertTrue(msgHevc.contains("H.265"))
    }
}
