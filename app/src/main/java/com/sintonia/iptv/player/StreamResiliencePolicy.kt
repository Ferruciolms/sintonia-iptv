package com.sintonia.iptv.player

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
}
