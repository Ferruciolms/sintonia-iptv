package com.sintonia.iptv.domain.catalog

import com.sintonia.iptv.data.local.EpisodeEntity
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.SeriesEntity
import com.sintonia.iptv.data.local.WatchHistoryEntity

data class CleanedMetadata(
    val cleanTitle: String,
    val detectedYear: Int,
    val audioTag: String,
    val qualityTag: String,
    val normalizedGenre: String
)

enum class VodSortOrder(val label: String) {
    RECENT("Recentes"),
    RATING("Nota"),
    YEAR("Ano"),
    TITLE_AZ("A–Z")
}

object AudioTag {
    const val DUBLADO = "Dublado"
    const val LEGENDADO = "Legendado"
    const val DUAL = "Dual Áudio"
    const val NACIONAL = "Nacional"

    /** How a tag is shown on posters and details: subtitled is just "L", the rest as is. */
    fun badgeLabel(tag: String): String = if (tag == LEGENDADO) "L" else tag
}

object MetadataCleaner {
    private val LEADING_PROVIDER_TAG = Regex("""^(\s*[\[\(\|][^\]\)\|]{1,16}[\]\)\|]\s*)+""")
    private val TRAILING_BRACKETS = Regex("""\s*[\[\(](L|LEG|DUB|DUBLADO|LEGENDADO|DUAL|4K|UHD|FHD|HD|SD|CAM|HDR|H265|HEVC|1080P|720P|2160P)[\]\)]""", RegexOption.IGNORE_CASE)
    private val YEAR_IN_PARENS = Regex("""[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]""")
    private val YEAR_STANDALONE = Regex("""\b((?:19|20)\d{2})\b""")
    private val INLINE_NOISE = Regex("""\b(4K|UHD|FHD|1080P|720P|2160P|HDR10\+?|HEVC|H\.?265|CAMRIP|HDCAM|WEB-?DL|BLURAY)\b""", RegexOption.IGNORE_CASE)
    private val TRAILING_SEP = Regex("""\s*[-–|:/]+\s*$""")
    private val LEADING_SEP = Regex("""^\s*[-–|:/]+\s*""")
    private val MULTI_SPACE = Regex("""\s+""")

    // Pre-compiled audio & quality regexes (previously recompiled 9x per item across 50k+ items!)
    private val AUDIO_DUAL = Regex("""\b(dual|duplo\s*[aá]udio)\b""")
    private val AUDIO_LEG = Regex("""(\[l\]|\(l\)|\bleg\b|\blegendad[oa]s?\b|\bsub\b)""")
    private val AUDIO_DUB = Regex("""(\[dub\]|\bdub\b|\bdublad[oa]s?\b)""")
    private val AUDIO_NAC = Regex("""\b(nacional|nacionais|brasileir[oa]s?)\b""")
    private val QUALITY_4K = Regex("""\b(4k|uhd|2160p?)\b""")
    private val QUALITY_FHD = Regex("""\b(fhd|1080p?|full\s*hd)\b""")
    private val QUALITY_HD = Regex("""\b(hd|720p?)\b""")

    fun clean(
        rawTitle: String,
        categoryName: String = "",
        releaseDate: String = "",
        rawGenre: String = ""
    ): CleanedMetadata {
        val combined = if (categoryName.isEmpty()) rawTitle else "$rawTitle $categoryName"
        val audioTag = detectAudioTag(combined)
        val qualityTag = detectQualityTag(rawTitle)
        val detectedYear = detectYear(releaseDate, rawTitle)

        var title = rawTitle.trim()
        if (title.isNotEmpty()) {
            val firstChar = title[0]
            if (firstChar == '[' || firstChar == '(' || firstChar == '|') {
                title = LEADING_PROVIDER_TAG.replace(title, "")
            }
            if (title.indexOf('[') >= 0 || title.indexOf('(') >= 0) {
                title = TRAILING_BRACKETS.replace(title, "")
                title = YEAR_IN_PARENS.replace(title, "")
            }
            title = INLINE_NOISE.replace(title, "")
            title = TRAILING_SEP.replace(title, "")
            title = LEADING_SEP.replace(title, "")
            title = MULTI_SPACE.replace(title, " ").trim().ifBlank { rawTitle.trim() }
        }

        return CleanedMetadata(
            cleanTitle = title,
            detectedYear = detectedYear,
            audioTag = audioTag,
            qualityTag = qualityTag,
            normalizedGenre = normalizeGenres(rawGenre)
        )
    }

    fun detectAudioTag(text: String): String {
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
        return when {
            AUDIO_DUAL.containsMatchIn(lower) -> AudioTag.DUAL
            AUDIO_LEG.containsMatchIn(lower) -> AudioTag.LEGENDADO
            AUDIO_DUB.containsMatchIn(lower) -> AudioTag.DUBLADO
            AUDIO_NAC.containsMatchIn(lower) -> AudioTag.NACIONAL
            else -> ""
        }
    }

    fun detectQualityTag(text: String): String {
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
        return when {
            QUALITY_4K.containsMatchIn(lower) -> "4K"
            QUALITY_FHD.containsMatchIn(lower) -> "FHD"
            QUALITY_HD.containsMatchIn(lower) -> "HD"
            else -> ""
        }
    }

    fun detectYear(releaseDate: String, rawTitle: String): Int {
        val fromDate = YEAR_STANDALONE.find(releaseDate)?.groupValues?.get(1)?.toIntOrNull()
        if (fromDate != null && fromDate in 1900..2035) return fromDate
        val fromParens = YEAR_IN_PARENS.find(rawTitle)?.groupValues?.get(1)?.toIntOrNull()
        if (fromParens != null && fromParens in 1900..2035) return fromParens
        return 0
    }

    fun normalizeGenres(rawGenre: String): String {
        if (rawGenre.isBlank()) return ""
        return rawGenre.split(',', '/', '|', ';')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .joinToString(", ") { token ->
                token.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
    }

    fun filterAndSortMovies(
        movies: List<MovieEntity>,
        sortOrder: VodSortOrder,
        audioFilter: String? = null,
        genreFilter: String? = null,
        decadeFilter: Int? = null
    ): List<MovieEntity> {
        val filtered = movies.filter { m ->
            val audioOk = audioFilter.isNullOrBlank() || m.audioTag.equals(audioFilter, ignoreCase = true)
            val genreOk = genreFilter.isNullOrBlank() || m.genre.contains(genreFilter, ignoreCase = true)
            val year = if (m.detectedYear > 0) m.detectedYear else detectYear(m.releaseDate, m.name)
            val decadeOk = decadeFilter == null || (year in decadeFilter..(decadeFilter + 9))
            audioOk && genreOk && decadeOk
        }
        return when (sortOrder) {
            VodSortOrder.RECENT -> filtered.sortedByDescending { it.addedEpochSec }
            VodSortOrder.RATING -> filtered.sortedWith(compareByDescending<MovieEntity> { it.rating }.thenBy { it.displayTitle().lowercase() })
            VodSortOrder.YEAR -> filtered.sortedWith(
                compareByDescending<MovieEntity> { if (it.detectedYear > 0) it.detectedYear else detectYear(it.releaseDate, it.name) }
                    .thenByDescending { it.rating }
            )
            VodSortOrder.TITLE_AZ -> filtered.sortedBy { it.displayTitle().lowercase() }
        }
    }

    fun filterAndSortSeries(
        series: List<SeriesEntity>,
        sortOrder: VodSortOrder,
        audioFilter: String? = null,
        genreFilter: String? = null,
        decadeFilter: Int? = null
    ): List<SeriesEntity> {
        val filtered = series.filter { s ->
            val audioOk = audioFilter.isNullOrBlank() || s.audioTag.equals(audioFilter, ignoreCase = true)
            val genreOk = genreFilter.isNullOrBlank() || s.genre.contains(genreFilter, ignoreCase = true)
            val year = if (s.detectedYear > 0) s.detectedYear else detectYear(s.releaseDate, s.name)
            val decadeOk = decadeFilter == null || (year in decadeFilter..(decadeFilter + 9))
            audioOk && genreOk && decadeOk
        }
        return when (sortOrder) {
            VodSortOrder.RECENT -> filtered.sortedByDescending { it.lastModifiedEpochSec }
            VodSortOrder.RATING -> filtered.sortedWith(compareByDescending<SeriesEntity> { it.rating }.thenBy { it.displayTitle().lowercase() })
            VodSortOrder.YEAR -> filtered.sortedWith(
                compareByDescending<SeriesEntity> { if (it.detectedYear > 0) it.detectedYear else detectYear(it.releaseDate, it.name) }
                    .thenByDescending { it.rating }
            )
            VodSortOrder.TITLE_AZ -> filtered.sortedBy { it.displayTitle().lowercase() }
        }
    }
}

fun MovieEntity.displayTitle(): String = cleanTitle.ifBlank { name }
fun SeriesEntity.displayTitle(): String = cleanTitle.ifBlank { name }

data class NextEpisodeCta(
    val episode: EpisodeEntity,
    val isResuming: Boolean,
    val label: String
)

object SeriesMarathonHelper {
    fun isEpisodeCompleted(history: WatchHistoryEntity?): Boolean {
        if (history == null) return false
        if (history.isCompleted) return true
        if (history.durationMs <= 0L) return false
        return (history.positionMs.toFloat() / history.durationMs.toFloat()) >= 0.92f
    }

    fun resolveNextEpisodeCta(
        episodes: List<EpisodeEntity>,
        historyByEpisodeId: Map<Long, WatchHistoryEntity>
    ): NextEpisodeCta? {
        if (episodes.isEmpty()) return null
        val sorted = episodes.sortedWith(compareBy<EpisodeEntity> { it.seasonNumber }.thenBy { it.episodeNumber })

        // 1. Most recently watched episode that is still in progress
        val inProgress = sorted
            .mapNotNull { ep -> historyByEpisodeId[ep.episodeId]?.let { ep to it } }
            .filter { (_, h) -> !isEpisodeCompleted(h) && h.positionMs > 0L }
            .maxByOrNull { (_, h) -> h.lastWatchedAt }
        if (inProgress != null) {
            val ep = inProgress.first
            return NextEpisodeCta(
                episode = ep,
                isResuming = true,
                label = "Continuar T${ep.seasonNumber}:E${ep.episodeNumber}"
            )
        }

        // 2. Next unwatched episode after the last completed episode
        val lastCompletedIdx = sorted.indexOfLast { ep -> isEpisodeCompleted(historyByEpisodeId[ep.episodeId]) }
        if (lastCompletedIdx >= 0 && lastCompletedIdx + 1 < sorted.size) {
            val next = sorted[lastCompletedIdx + 1]
            return NextEpisodeCta(
                episode = next,
                isResuming = false,
                label = "Continuar T${next.seasonNumber}:E${next.episodeNumber}"
            )
        }

        // 3. Default to first episode
        val first = sorted.first()
        return NextEpisodeCta(
            episode = first,
            isResuming = false,
            label = "Assistir T${first.seasonNumber}:E${first.episodeNumber}"
        )
    }
}
