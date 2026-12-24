package com.sintonia.iptv.data.epg

import java.text.Normalizer

object ChannelNameNormalizer {
    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val QUALITY_TAGS = Regex(
        """\b(uhd|fhd|hd|sd|4k|8k|hevc|h265|h264|60fps|50fps|raw|vip|br|pt|us|uk|sp|rj)\b""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM = Regex("[^a-z0-9\\s]")
    private val SPACES = Regex("\\s+")

    fun normalize(name: String): String {
        if (name.isBlank()) return ""
        var hasNonAscii = false
        for (i in name.indices) {
            if (name[i].code > 127) {
                hasNonAscii = true
                break
            }
        }
        val noDiacritics = if (hasNonAscii) {
            DIACRITICS.replace(Normalizer.normalize(name, Normalizer.Form.NFD), "")
        } else {
            name
        }
        val noQuality = QUALITY_TAGS.replace(noDiacritics.lowercase(), " ")
        val clean = NON_ALNUM.replace(noQuality, " ")
        return SPACES.replace(clean, " ").trim()
    }
}
