package com.sintonia.iptv.ui.live

import com.sintonia.iptv.data.local.ProgramEntity
import com.sintonia.iptv.ui.components.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Short time line shown above each program of a channel row. */
internal fun liveProgramLabel(program: ProgramEntity, isNext: Boolean, nowMs: Long): String {
    if (program.startEpochMs <= nowMs) return "Agora · até ${Formatters.formatTime(program.endEpochMs)}"
    val time = Formatters.formatTime(program.startEpochMs)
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
