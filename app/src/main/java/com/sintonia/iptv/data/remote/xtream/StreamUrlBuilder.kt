package com.sintonia.iptv.data.remote.xtream

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object StreamUrlBuilder {
    private val TIMESHIFT_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm")

    fun normalizeBaseUrl(raw: String): String {
        var trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed = "http://$trimmed"
        }
        return trimmed
    }

    fun sourceUrl(raw: String, server: Boolean = false): String {
        val value = raw.trim()
        val url = if ("://" in value) value else "http://$value"
        val parsed = url.toHttpUrlOrNull()
        require(value.isNotBlank() && parsed != null && parsed.host.isNotBlank()) {
            "Informe uma URL HTTP ou HTTPS válida."
        }
        if (!server) return url
        require(parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.query == null && parsed.fragment == null) {
            "Informe apenas o endereço do servidor Xtream, sem credenciais ou parâmetros."
        }
        return url.trimEnd('/')
    }

    fun playerApiUrl(baseUrl: String): String = "${normalizeBaseUrl(baseUrl)}/player_api.php"

    fun xmltvUrl(baseUrl: String, username: String, password: String): String {
        val u = URLEncoder.encode(username, "UTF-8")
        val p = URLEncoder.encode(password, "UTF-8")
        return "${normalizeBaseUrl(baseUrl)}/xmltv.php?username=$u&password=$p"
    }

    fun live(baseUrl: String, username: String, password: String, streamId: Long, ext: String = "ts"): String {
        val cleanExt = ext.trim().trimStart('.').ifBlank { "ts" }
        val u = encodePathSegment(username)
        val p = encodePathSegment(password)
        return "${normalizeBaseUrl(baseUrl)}/live/$u/$p/$streamId.$cleanExt"
    }

    fun movie(baseUrl: String, username: String, password: String, streamId: Long, ext: String = "mp4"): String {
        val cleanExt = ext.trim().trimStart('.').ifBlank { "mp4" }
        val u = encodePathSegment(username)
        val p = encodePathSegment(password)
        return "${normalizeBaseUrl(baseUrl)}/movie/$u/$p/$streamId.$cleanExt"
    }

    fun episode(baseUrl: String, username: String, password: String, episodeId: Long, ext: String = "mp4"): String {
        val cleanExt = ext.trim().trimStart('.').ifBlank { "mp4" }
        val u = encodePathSegment(username)
        val p = encodePathSegment(password)
        return "${normalizeBaseUrl(baseUrl)}/series/$u/$p/$episodeId.$cleanExt"
    }

    fun timeshift(
        baseUrl: String,
        username: String,
        password: String,
        streamId: Long,
        startUtcEpochMs: Long,
        durationMinutes: Int,
        serverTimezone: String = "UTC",
        ext: String = "ts"
    ): String {
        val zone = runCatching { ZoneId.of(serverTimezone) }.getOrDefault(ZoneId.of("UTC"))
        val start = ZonedDateTime.ofInstant(Instant.ofEpochMilli(startUtcEpochMs), zone)
        return timeshift(baseUrl, username, password, streamId, start, durationMinutes, ext)
    }

    fun timeshift(
        baseUrl: String,
        username: String,
        password: String,
        streamId: Long,
        start: ZonedDateTime,
        durationMinutes: Int,
        ext: String = "ts"
    ): String {
        val cleanExt = ext.trim().trimStart('.').ifBlank { "ts" }
        val duration = durationMinutes.coerceAtLeast(1)
        val formattedStart = start.format(TIMESHIFT_FORMAT)
        val u = encodePathSegment(username)
        val p = encodePathSegment(password)
        return "${normalizeBaseUrl(baseUrl)}/timeshift/$u/$p/$duration/$formattedStart/$streamId.$cleanExt"
    }

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
}
