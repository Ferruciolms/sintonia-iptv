package com.sintonia.iptv.data.remote.m3u

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

enum class M3uEntryKind { LIVE, MOVIE, SERIES }

data class M3uEntry(
    val title: String,
    val url: String,
    val tvgId: String = "",
    val tvgName: String = "",
    val tvgLogo: String = "",
    val groupTitle: String = "",
    val catchup: String = "",
    val catchupDays: Int = 0,
    val catchupSource: String = "",
    val userAgent: String? = null,
    val referrer: String? = null,
    val kind: M3uEntryKind = M3uEntryKind.LIVE
)

data class M3uPlaylist(
    val epgUrl: String?,
    val entries: List<M3uEntry>
)

object M3uParser {
    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val VIDEO_EXT_REGEX = Regex("""\.(mp4|mkv|avi|mov|wmv|flv|webm)(\?.*)?$""", RegexOption.IGNORE_CASE)
    private val SERIES_NAME_REGEX = Regex("""\bS\d{1,2}\s*E\d{1,3}\b""", RegexOption.IGNORE_CASE)

    fun parse(input: InputStream): M3uPlaylist {
        val entries = mutableListOf<M3uEntry>()
        val epgUrl = parseStreaming(input) { entries += it }
        return M3uPlaylist(epgUrl = epgUrl, entries = entries)
    }

    fun parseStreaming(input: InputStream, onEntry: (M3uEntry) -> Unit): String? {
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        var epgUrl: String? = null

        var pendingAttrs: Map<String, String>? = null
        var pendingTitle = ""
        var pendingUa: String? = null
        var pendingRef: String? = null

        reader.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachLine

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = parseAttributes(line)
                    val rawEpg = attrs["x-tvg-url"] ?: attrs["url-tvg"]
                    if (!rawEpg.isNullOrBlank()) {
                        epgUrl = rawEpg.split(',').firstOrNull()?.trim()
                    }
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val splitIdx = findTitleComma(line)
                    val headerPart = if (splitIdx >= 0) line.substring(0, splitIdx) else line
                    pendingTitle = if (splitIdx >= 0) line.substring(splitIdx + 1).trim() else ""
                    pendingAttrs = parseAttributes(headerPart)
                    pendingUa = null
                    pendingRef = null
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':', "")
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) ->
                            pendingUa = opt.substringAfter('=').trim()
                        opt.startsWith("http-referrer=", ignoreCase = true) ->
                            pendingRef = opt.substringAfter('=').trim()
                    }
                }
                line.startsWith("#") -> {
                    // Other directive/comment ignored
                }
                else -> {
                    val attrs = pendingAttrs
                    if (attrs != null) {
                        val title = pendingTitle.ifBlank { attrs["tvg-name"].orEmpty() }.ifBlank { "Sem título" }
                        val group = attrs["group-title"].orEmpty().ifBlank { "Geral" }
                        val kind = classify(title, group, line)
                        onEntry(
                            M3uEntry(
                                title = title,
                                url = line,
                                tvgId = attrs["tvg-id"].orEmpty(),
                                tvgName = attrs["tvg-name"].orEmpty(),
                                tvgLogo = attrs["tvg-logo"].orEmpty(),
                                groupTitle = group,
                                catchup = attrs["catchup"].orEmpty(),
                                catchupDays = attrs["catchup-days"]?.toIntOrNull() ?: 0,
                                catchupSource = attrs["catchup-source"].orEmpty(),
                                userAgent = pendingUa,
                                referrer = pendingRef,
                                kind = kind
                            )
                        )
                        pendingAttrs = null
                        pendingTitle = ""
                        pendingUa = null
                        pendingRef = null
                    }
                }
            }
        }
        return epgUrl
    }

    internal fun parseAttributes(line: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (match in ATTR_REGEX.findAll(line)) {
            map[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
        }
        return map
    }

    /** Finds the comma separating EXTINF attributes from the channel title (ignoring commas inside quotes). */
    internal fun findTitleComma(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }

    internal fun classify(title: String, group: String, url: String): M3uEntryKind {
        val lowerUrl = url.lowercase()
        val lowerGroup = group.lowercase()
        return when {
            lowerUrl.contains("/series/") || SERIES_NAME_REGEX.containsMatchIn(title) ||
                lowerGroup.contains("série") || lowerGroup.contains("serie") -> M3uEntryKind.SERIES
            lowerUrl.contains("/movie/") || VIDEO_EXT_REGEX.containsMatchIn(lowerUrl) ||
                lowerGroup.contains("filme") || lowerGroup.contains("movie") || lowerGroup.contains("vod") -> M3uEntryKind.MOVIE
            else -> M3uEntryKind.LIVE
        }
    }
}
