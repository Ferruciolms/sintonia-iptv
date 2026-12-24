package com.sintonia.iptv.data.epg

/**
 * Zero-allocation XMLTV timestamp parser.
 * Parses formats such as:
 * - "20261222110000 -0300"
 * - "20261222110000 +0000"
 * - "20261222110000-0300"
 * - "20261222110000" (assumed UTC)
 */
object XmltvDateParser {
    private val DAYS_IN_MONTH = intArrayOf(0, 31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

    fun parseToEpochMillis(raw: String?): Long? {
        if (raw == null) return null
        val len = raw.length
        var start = 0
        while (start < len && raw[start] <= ' ') start++
        var end = len
        while (end > start && raw[end - 1] <= ' ') end--
        if (end - start < 14) return null

        val year = parseDigits(raw, start, 4) ?: return null
        val month = parseDigits(raw, start + 4, 2) ?: return null
        val day = parseDigits(raw, start + 6, 2) ?: return null
        val hour = parseDigits(raw, start + 8, 2) ?: return null
        val minute = parseDigits(raw, start + 10, 2) ?: return null
        val second = parseDigits(raw, start + 12, 2) ?: return null

        if (month !in 1..12 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val maxDay = if (month == 2 && isLeapYear(year)) 29 else DAYS_IN_MONTH[month]
        if (day !in 1..maxDay) return null

        var offsetSec = 0L
        var i = start + 14
        while (i < end && raw[i] <= ' ') i++
        if (i < end) {
            offsetSec = parseOffsetSeconds(raw, i, end)
        }

        val epochDays = daysFromCivil(year, month, day)
        val epochSec = epochDays * 86_400L + hour * 3_600L + minute * 60L + second - offsetSec
        return epochSec * 1_000L
    }

    private fun parseDigits(s: String, offset: Int, count: Int): Int? {
        var acc = 0
        for (i in offset until offset + count) {
            val d = s[i] - '0'
            if (d !in 0..9) return null
            acc = acc * 10 + d
        }
        return acc
    }

    private fun parseOffsetSeconds(s: String, start: Int, end: Int): Long {
        val c0 = s[start]
        if (c0 == 'Z' || c0 == 'z' || c0 == 'U' || c0 == 'u') return 0L
        val sign = when (c0) {
            '+' -> 1L
            '-' -> -1L
            else -> return 0L
        }
        var p = start + 1
        if (p + 2 > end) return 0L
        val h = parseDigits(s, p, 2) ?: return 0L
        p += 2
        if (p < end && s[p] == ':') p++
        val m = if (p + 2 <= end) (parseDigits(s, p, 2) ?: 0) else 0
        if (h > 18 || m > 59) return 0L
        return sign * (h * 3_600L + m * 60L)
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    /** Howard Hinnant's branchless proleptic Gregorian days-since-1970-01-01 formula. */
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (year - if (month <= 2) 1 else 0).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }
}
