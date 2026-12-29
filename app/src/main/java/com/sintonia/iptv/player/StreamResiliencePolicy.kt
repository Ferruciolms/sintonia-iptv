package com.sintonia.iptv.player

import com.sintonia.iptv.domain.catalog.ChannelVariant

enum class RecoveryActionType {
    RETRY_SAME_STREAM,
    SWITCH_FORMAT,
    GIVE_UP
}

data class RecoveryDecision(
    val action: RecoveryActionType,
    val delayMs: Long = 0L,
    val nextFormat: String? = null,
    val nextAttempt: Int = 0
)

data class TimeshiftRequest(
    val startEpochMs: Long,
    val durationMinutes: Int,
    val title: String
)

object StreamResiliencePolicy {
    const val FIRST_FRAME_TIMEOUT_MS = 4_500L
    const val LIVE_STARTUP_TIMEOUT_MS = 15_000L
    const val MAX_RETRIES = 3
    private val BACKOFF_MS = longArrayOf(1_500L, 3_000L, 6_000L)

    fun alternateFormat(currentFormat: String): String =
        if (currentFormat.equals("m3u8", ignoreCase = true)) "ts" else "m3u8"

    fun decideRecovery(
        attemptSoFar: Int,
        isLiveXtream: Boolean,
        autoFallbackEnabled: Boolean,
        hasTriedFormatFallback: Boolean,
        currentFormat: String
    ): RecoveryDecision {
        if (attemptSoFar < MAX_RETRIES) {
            val delay = BACKOFF_MS.getOrElse(attemptSoFar) { BACKOFF_MS.last() }
            return RecoveryDecision(
                action = RecoveryActionType.RETRY_SAME_STREAM,
                delayMs = delay,
                nextAttempt = attemptSoFar + 1
            )
        }
        if (isLiveXtream && autoFallbackEnabled && !hasTriedFormatFallback) {
            return RecoveryDecision(
                action = RecoveryActionType.SWITCH_FORMAT,
                delayMs = 500L,
                nextFormat = alternateFormat(currentFormat),
                nextAttempt = 0
            )
        }
        return RecoveryDecision(action = RecoveryActionType.GIVE_UP, nextAttempt = attemptSoFar)
    }

    /**
     * Computes a provider-backed timeshift/catch-up window starting [rewindSeconds] ago
     * (clamped to the channel's catch-up archive window).
     */
    fun computeTimeshiftWindow(
        nowEpochMs: Long,
        rewindSeconds: Long,
        programStartMs: Long?,
        programEndMs: Long?,
        programTitle: String?,
        channelName: String,
        catchupDays: Int
    ): TimeshiftRequest {
        val maxBackMs = catchupDays.coerceAtLeast(1) * 24L * 3_600_000L
        val rawStart = nowEpochMs - (rewindSeconds.coerceAtLeast(15L) * 1_000L)
        val clampedStart = rawStart.coerceAtLeast(nowEpochMs - maxBackMs)
        val endMs = programEndMs?.takeIf { it > clampedStart } ?: (nowEpochMs + 60 * 60_000L)
        val durationMin = (((endMs - clampedStart) / 60_000L).toInt()).coerceIn(5, 240)
        return TimeshiftRequest(
            startEpochMs = clampedStart,
            durationMinutes = durationMin,
            title = programTitle?.takeIf { it.isNotBlank() } ?: channelName
        )
    }

    /**
     * Picks the best untested fallback variant when the current stream fails to decode video
     * (e.g. 4K or H.265/HEVC on a 1080p-only TV stick).
     * Prefers non-4K/8K and non-H265/HEVC variants sorted from highest to lowest quality score.
     */
    fun selectBestCompatibleVariant(
        variants: List<ChannelVariant>,
        failedVariantIds: Set<Long>,
        currentStreamId: Long
    ): ChannelVariant? {
        val candidates = variants.filter {
            it.channel.streamId != currentStreamId && it.channel.streamId !in failedVariantIds
        }
        if (candidates.isEmpty()) return null
        return candidates.sortedWith(
            compareByDescending<ChannelVariant> { !isHighRiskForLowPerfStick(it.qualityLabel) }
                .thenByDescending { it.qualityScore }
        ).firstOrNull()
    }

    fun isHighRiskForLowPerfStick(label: String): Boolean {
        val upper = label.uppercase()
        return upper.contains("4K") || upper.contains("8K") || upper.contains("UHD") ||
            upper.contains("H265") || upper.contains("H.265") || upper.contains("HEVC")
    }

    fun buildUnsupportedVideoMessage(
        videoWidth: Int,
        videoHeight: Int,
        mimeType: String?,
        title: String
    ): String {
        val upperTitle = title.uppercase()
        val is4k = videoWidth >= 3000 || videoHeight >= 1800 ||
            upperTitle.contains("4K") || upperTitle.contains("UHD") || upperTitle.contains("2160")
        val isHevc = mimeType?.contains("hevc", ignoreCase = true) == true ||
            mimeType?.contains("hvc1", ignoreCase = true) == true ||
            upperTitle.contains("H265") || upperTitle.contains("H.265") || upperTitle.contains("HEVC")
        return when {
            is4k -> {
                val res = if (videoWidth > 0 && videoHeight > 0) " (${videoWidth}x${videoHeight})" else ""
                "Este vídeo está em 4K$res e não é suportado pelo hardware deste dispositivo. Escolha uma versão FHD ou HD."
            }
            isHevc ->
                "Este vídeo usa codec H.265 (HEVC) não suportado por este dispositivo. Escolha uma versão H.264 / FHD / HD."
            else ->
                "Sem imagem. Tente novamente ou escolha outra qualidade."
        }
    }
}
