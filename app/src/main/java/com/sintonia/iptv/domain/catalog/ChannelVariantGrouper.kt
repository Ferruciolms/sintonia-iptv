package com.sintonia.iptv.domain.catalog

import androidx.compose.runtime.Immutable
import com.sintonia.iptv.data.local.ChannelEntity
import java.text.Normalizer

@Immutable
data class ChannelVariant(
    val channel: ChannelEntity,
    val qualityLabel: String,
    val qualityScore: Int
)

@Immutable
data class GroupedChannel(
    val canonicalKey: String,
    val displayName: String,
    val primary: ChannelEntity,
    val variants: List<ChannelVariant>
) {
    // Toggle the variant that lit the heart, even if the preferred quality has changed.
    fun favoriteTarget(favoriteIds: Set<Long>): Long =
        variants.firstOrNull { it.channel.streamId in favoriteIds }?.channel?.streamId ?: primary.streamId
}

/**
 * Consolidates duplicate live channel variants (e.g., "Globo SD", "Globo HD", "Globo FHD", "Globo 4K H265")
 * into a single visual channel entry while preserving all streams as selectable quality sources.
 */
object ChannelVariantGrouper {

    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val BRACKET_PREFIX = Regex("""^[\[\(\|][^\]\)\|]{1,12}[\]\)\|]\s*""")
    private val VARIANT_TOKENS = Regex(
        """\b(8k|4k|uhd|fhd|full\s*hd|hd|sd|hevc|h\.?265|h\.?264|60\s*fps|50\s*fps|30\s*fps|raw|vip|backup|bkp|alt|op[çc][aã]o\s*\d+|s\d+|low|hq)\b""",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE = Regex("\\s+")
    private val PUNCT = Regex("""[\|\-\[\]\(\)\._]+""")
    private val EMPTY_BRACKETS = Regex("""[\(\[]\s*[\)\]]""")
    private val TRAILING_PIPE_DASH = Regex("""\s*[\|\-]+\s*$""")

    // Pre-compiled quality regexes (avoid recompiling per channel during live list rendering)
    private val Q_8K = Regex("""\b(8k)\b""")
    private val Q_4K = Regex("""\b(4k|uhd|2160p?)\b""")
    private val Q_FHD = Regex("""\b(fhd|full\s*hd|1080p?)\b""")
    private val Q_HD = Regex("""\b(hd|720p?)\b""")
    private val Q_SD = Regex("""\b(sd|480p?)\b""")
    private val Q_HEVC = Regex("""\b(hevc|h\.?265)\b""")
    private val Q_60FPS = Regex("""\b(60\s*fps)\b""")
    private val Q_50FPS = Regex("""\b(50\s*fps)\b""")

    fun extractQuality(name: String): Pair<String, Int> {
        val lower = name.lowercase()
        val base = when {
            Q_8K.containsMatchIn(lower) -> "8K" to 600
            Q_4K.containsMatchIn(lower) -> "4K" to 500
            Q_FHD.containsMatchIn(lower) -> "FHD" to 400
            Q_HD.containsMatchIn(lower) -> "HD" to 300
            Q_SD.containsMatchIn(lower) -> "SD" to 100
            else -> "Padrão" to 250
        }
        var score = base.second
        var suffix: String? = null
        if (Q_HEVC.containsMatchIn(lower)) {
            score += 20
            suffix = "H265"
        }
        if (Q_60FPS.containsMatchIn(lower)) {
            score += 15
            suffix = if (suffix == null) "60fps" else "$suffix 60fps"
        } else if (Q_50FPS.containsMatchIn(lower)) {
            score += 10
            suffix = if (suffix == null) "50fps" else "$suffix 50fps"
        }
        val label = if (suffix == null) base.first else "${base.first} $suffix"
        return label to score
    }

    fun canonicalKey(name: String): String {
        val stripped = BRACKET_PREFIX.replace(name.trim(), "")
        val noDiacritics = stripDiacriticsFast(stripped).lowercase()
        val noVariants = VARIANT_TOKENS.replace(noDiacritics, " ")
        val noPunct = PUNCT.replace(noVariants, " ")
        return MULTI_SPACE.replace(noPunct, " ").trim()
    }

    fun cleanDisplayName(name: String): String {
        val stripped = BRACKET_PREFIX.replace(name.trim(), "")
        val noVariants = VARIANT_TOKENS.replace(stripped, " ")
        val cleaned = TRAILING_PIPE_DASH.replace(EMPTY_BRACKETS.replace(noVariants, ""), "")
        return MULTI_SPACE.replace(cleaned, " ").trim().ifBlank { name.trim() }
    }

    private fun stripDiacriticsFast(input: String): String {
        for (i in input.indices) {
            if (input[i].code > 127) {
                return DIACRITICS.replace(Normalizer.normalize(input, Normalizer.Form.NFD), "")
            }
        }
        return input
    }

    fun group(channels: List<ChannelEntity>, enabled: Boolean = true): List<GroupedChannel> {
        if (!enabled) {
            return channels.map { ch ->
                val (qLabel, qScore) = extractQuality(ch.name)
                GroupedChannel(
                    canonicalKey = "raw_${ch.streamId}",
                    displayName = ch.name,
                    primary = ch,
                    variants = listOf(ChannelVariant(ch, qLabel, qScore))
                )
            }
        }

        val orderedGroups = LinkedHashMap<String, MutableList<ChannelEntity>>()
        for (ch in channels) {
            val key = canonicalKey(ch.name).ifBlank { "raw_${ch.streamId}" }
            orderedGroups.getOrPut(key) { mutableListOf() }.add(ch)
        }

        return orderedGroups.map { (key, list) ->
            val variants = list.map { ch ->
                val (label, score) = extractQuality(ch.name)
                ChannelVariant(ch, label, score)
            }.sortedWith(
                compareByDescending<ChannelVariant> { it.qualityScore }
                    .thenBy { it.channel.channelNumber }
            )
            val primary = variants.first().channel
            val display = if (variants.size > 1) cleanDisplayName(primary.name) else primary.name
            GroupedChannel(
                canonicalKey = key,
                displayName = display,
                primary = primary,
                variants = variants
            )
        }
    }

    fun findGroupForChannel(channels: List<ChannelEntity>, channelId: Long): GroupedChannel? {
        val target = channels.firstOrNull { it.streamId == channelId } ?: return null
        val targetKey = canonicalKey(target.name)
        val matching = channels.filter { canonicalKey(it.name) == targetKey }
        val variants = matching.map { ch ->
            val (label, score) = extractQuality(ch.name)
            ChannelVariant(ch, label, score)
        }.sortedByDescending { it.qualityScore }
        return GroupedChannel(
            canonicalKey = targetKey,
            displayName = if (variants.size > 1) cleanDisplayName(target.name) else target.name,
            primary = target,
            variants = variants
        )
    }
}
