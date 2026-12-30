package com.sintonia.iptv.ui.live

import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.ui.components.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val ENDING_SOON_MS = 10 * 60_000L

/** True for what is on air with ten minutes or less to go. */
internal fun isEndingSoon(program: ProgramEntity, nowMs: Long): Boolean =
    program.startEpochMs <= nowMs && program.endEpochMs - nowMs <= ENDING_SOON_MS

/**
 * Time line shown above each program of a channel row: how long is left of what is on air, and
 * from when to when for what comes after.
 */
internal fun liveProgramLabel(program: ProgramEntity, isNext: Boolean, nowMs: Long): String {
    if (program.startEpochMs <= nowMs) {
        val minutes = ((program.endEpochMs - nowMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        val left = if (minutes < 60) "$minutes min" else "%d h %02d".format(minutes / 60, minutes % 60)
        return "Faltam $left · até ${Formatters.formatTime(program.endEpochMs)}"
    }
    val time = "${Formatters.formatTime(program.startEpochMs)} – ${Formatters.formatTime(program.endEpochMs)}"
    return when (val days = calendarDaysBetween(nowMs, program.startEpochMs)) {
        0 -> if (isNext) "A seguir · $time" else time
        1 -> "Amanhã · $time"
        else -> {
            val pattern = if (days < 7) "EEE" else "dd/MM"
            val day = SimpleDateFormat(pattern, Locale("pt", "BR")).format(Date(program.startEpochMs))
            "${day.replaceFirstChar { it.uppercase() }} · $time"
        }
    }
}

/** When an already aired program started, for the catch-up list. */
internal fun pastProgramTime(program: ProgramEntity, nowMs: Long): String {
    val day = when (calendarDaysBetween(program.startEpochMs, nowMs)) {
        0 -> "Hoje"
        1 -> "Ontem"
        else -> SimpleDateFormat("dd/MM", Locale("pt", "BR")).format(Date(program.startEpochMs))
    }
    return "$day ${Formatters.formatTime(program.startEpochMs)}"
}

private fun calendarDaysBetween(fromMs: Long, toMs: Long): Int {
    fun noon(ms: Long) = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    // Rounded, so a daylight saving change does not turn one day into zero
    return Math.round((noon(toMs) - noon(fromMs)) / 86_400_000.0).toInt()
}
