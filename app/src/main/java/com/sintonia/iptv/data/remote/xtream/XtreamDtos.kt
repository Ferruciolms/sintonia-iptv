package com.sintonia.iptv.data.remote.xtream

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class XtreamAuthResponse(
    @SerialName("user_info") val userInfo: XtreamUserInfo? = null,
    @SerialName("server_info") val serverInfo: XtreamServerInfo? = null
)

@Serializable
data class XtreamUserInfo(
    @Serializable(with = LenientStringSerializer::class) val username: String = "",
    @Serializable(with = LenientStringSerializer::class) val status: String = "",
    @Serializable(with = LenientIntSerializer::class) val auth: Int = 0,
    @SerialName("exp_date") @Serializable(with = LenientLongSerializer::class) val expDate: Long = 0L,
    @SerialName("is_trial") @Serializable(with = LenientStringSerializer::class) val isTrial: String = "0",
    @SerialName("active_cons") @Serializable(with = LenientIntSerializer::class) val activeCons: Int = 0,
    @SerialName("max_connections") @Serializable(with = LenientIntSerializer::class) val maxConnections: Int = 1,
    @SerialName("allowed_output_formats")
    @Serializable(with = LenientStringListSerializer::class)
    val allowedOutputFormats: List<String> = emptyList()
)

@Serializable
data class XtreamServerInfo(
    @Serializable(with = LenientStringSerializer::class) val url: String = "",
    @Serializable(with = LenientStringSerializer::class) val port: String = "",
    @SerialName("https_port") @Serializable(with = LenientStringSerializer::class) val httpsPort: String = "",
    @SerialName("server_protocol") @Serializable(with = LenientStringSerializer::class) val serverProtocol: String = "http",
    @Serializable(with = LenientStringSerializer::class) val timezone: String = "UTC",
    @SerialName("timestamp_now") @Serializable(with = LenientLongSerializer::class) val timestampNow: Long = 0L
)

@Serializable
data class XtreamCategoryDto(
    @SerialName("category_id") @Serializable(with = LenientStringSerializer::class) val categoryId: String = "",
    @SerialName("category_name") @Serializable(with = LenientStringSerializer::class) val categoryName: String = "",
    @SerialName("parent_id") @Serializable(with = LenientIntSerializer::class) val parentId: Int = 0
)

@Serializable
data class XtreamLiveStreamDto(
    @Serializable(with = LenientIntSerializer::class) val num: Int = 0,
    @Serializable(with = LenientStringSerializer::class) val name: String = "",
    @SerialName("stream_type") @Serializable(with = LenientStringSerializer::class) val streamType: String = "live",
    @SerialName("stream_id") @Serializable(with = LenientLongSerializer::class) val streamId: Long = 0L,
    @SerialName("stream_icon") @Serializable(with = LenientStringSerializer::class) val streamIcon: String = "",
    @SerialName("epg_channel_id") @Serializable(with = LenientStringSerializer::class) val epgChannelId: String = "",
    @Serializable(with = LenientLongSerializer::class) val added: Long = 0L,
    @SerialName("category_id") @Serializable(with = LenientStringSerializer::class) val categoryId: String = "",
    @SerialName("tv_archive") @Serializable(with = LenientIntSerializer::class) val tvArchive: Int = 0,
    @SerialName("tv_archive_duration") @Serializable(with = LenientIntSerializer::class) val tvArchiveDuration: Int = 0,
    @SerialName("direct_source") @Serializable(with = LenientStringSerializer::class) val directSource: String = ""
)

@Serializable
data class XtreamVodStreamDto(
    @Serializable(with = LenientIntSerializer::class) val num: Int = 0,
    @Serializable(with = LenientStringSerializer::class) val name: String = "",
    @SerialName("stream_type") @Serializable(with = LenientStringSerializer::class) val streamType: String = "movie",
    @SerialName("stream_id") @Serializable(with = LenientLongSerializer::class) val streamId: Long = 0L,
    @SerialName("stream_icon") @Serializable(with = LenientStringSerializer::class) val streamIcon: String = "",
    @Serializable(with = LenientDoubleSerializer::class) val rating: Double = 0.0,
    @SerialName("rating_5based") @Serializable(with = LenientDoubleSerializer::class) val rating5Based: Double = 0.0,
    @Serializable(with = LenientLongSerializer::class) val added: Long = 0L,
    @SerialName("category_id") @Serializable(with = LenientStringSerializer::class) val categoryId: String = "",
    @SerialName("container_extension") @Serializable(with = LenientStringSerializer::class) val containerExtension: String = "mp4",
    @SerialName("direct_source") @Serializable(with = LenientStringSerializer::class) val directSource: String = ""
)

@Serializable
data class XtreamSeriesDto(
    @Serializable(with = LenientIntSerializer::class) val num: Int = 0,
    @Serializable(with = LenientStringSerializer::class) val name: String = "",
    @SerialName("series_id") @Serializable(with = LenientLongSerializer::class) val seriesId: Long = 0L,
    @Serializable(with = LenientStringSerializer::class) val cover: String = "",
    @Serializable(with = LenientStringSerializer::class) val plot: String = "",
    @Serializable(with = LenientStringSerializer::class) val cast: String = "",
    @Serializable(with = LenientStringSerializer::class) val director: String = "",
    @Serializable(with = LenientStringSerializer::class) val genre: String = "",
    @SerialName("releaseDate") @Serializable(with = LenientStringSerializer::class) val releaseDate: String = "",
    @SerialName("last_modified") @Serializable(with = LenientLongSerializer::class) val lastModified: Long = 0L,
    @Serializable(with = LenientDoubleSerializer::class) val rating: Double = 0.0,
    @SerialName("rating_5based") @Serializable(with = LenientDoubleSerializer::class) val rating5Based: Double = 0.0,
    @SerialName("backdrop_path") @Serializable(with = LenientStringListSerializer::class) val backdropPath: List<String> = emptyList(),
    @SerialName("youtube_trailer") @Serializable(with = LenientStringSerializer::class) val youtubeTrailer: String = "",
    @SerialName("episode_run_time") @Serializable(with = LenientIntSerializer::class) val episodeRunTime: Int = 0,
    @SerialName("category_id") @Serializable(with = LenientStringSerializer::class) val categoryId: String = ""
)

@Serializable
data class XtreamVodInfoResponse(
    val info: JsonElement? = null,
    @SerialName("movie_data") val movieData: JsonElement? = null
) {
    fun parsedInfo(): ParsedVodInfo {
        val obj = info as? JsonObject ?: return ParsedVodInfo()
        val backdrops = when (val bp = obj["backdrop_path"]) {
            is JsonArray -> bp.map { it.asLenientString() }.filter(String::isNotBlank)
            else -> bp.asLenientString().takeIf(String::isNotBlank)?.let(::listOf) ?: emptyList()
        }
        return ParsedVodInfo(
            plot = obj["plot"].asLenientString().ifBlank { obj["description"].asLenientString() },
            cast = obj["cast"].asLenientString().ifBlank { obj["actors"].asLenientString() },
            director = obj["director"].asLenientString(),
            genre = obj["genre"].asLenientString(),
            releaseDate = obj["releasedate"].asLenientString().ifBlank { obj["releaseDate"].asLenientString() },
            durationSecs = obj["duration_secs"].asLenientInt(),
            durationText = obj["duration"].asLenientString(),
            rating = obj["rating"].asLenientDouble(),
            backdropUrl = backdrops.firstOrNull().orEmpty(),
            posterUrl = obj["movie_image"].asLenientString().ifBlank { obj["cover_big"].asLenientString() },
            youtubeTrailer = obj["youtube_trailer"].asLenientString()
        )
    }
}

data class ParsedVodInfo(
    val plot: String = "",
    val cast: String = "",
    val director: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val durationSecs: Int = 0,
    val durationText: String = "",
    val rating: Double = 0.0,
    val backdropUrl: String = "",
    val posterUrl: String = "",
    val youtubeTrailer: String = ""
)

@Serializable
data class XtreamSeriesInfoResponse(
    val info: JsonElement? = null,
    val episodes: JsonElement? = null
) {
    fun parsedEpisodes(): List<ParsedEpisode> {
        val epsObj = episodes as? JsonObject ?: return emptyList()
        val result = mutableListOf<ParsedEpisode>()
        for ((seasonKey, seasonEl) in epsObj) {
            val arr = seasonEl as? JsonArray ?: continue
            val fallbackSeason = seasonKey.toIntOrNull() ?: 1
            for (epEl in arr) {
                val obj = epEl as? JsonObject ?: continue
                val infoObj = obj["info"] as? JsonObject
                val id = obj["id"].asLenientLong()
                if (id == 0L) continue
                result += ParsedEpisode(
                    episodeId = id,
                    seasonNumber = obj["season"].asLenientInt(fallbackSeason),
                    episodeNumber = obj["episode_num"].asLenientInt(),
                    title = obj["title"].asLenientString(),
                    containerExtension = obj["container_extension"].asLenientString("mp4"),
                    plot = infoObj?.get("plot").asLenientString(),
                    durationSecs = infoObj?.get("duration_secs").asLenientInt(),
                    posterUrl = infoObj?.get("movie_image").asLenientString()
                )
            }
        }
        return result.sortedWith(compareBy<ParsedEpisode> { it.seasonNumber }.thenBy { it.episodeNumber })
    }
}

data class ParsedEpisode(
    val episodeId: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val containerExtension: String,
    val plot: String,
    val durationSecs: Int,
    val posterUrl: String
)

@Serializable
data class XtreamShortEpgResponse(
    @SerialName("epg_listings") val epgListings: List<XtreamShortEpgItem> = emptyList()
)

@Serializable
data class XtreamShortEpgItem(
    @Serializable(with = LenientStringSerializer::class) val id: String = "",
    @SerialName("epg_id") @Serializable(with = LenientStringSerializer::class) val epgId: String = "",
    @Serializable(with = LenientStringSerializer::class) val title: String = "",
    @Serializable(with = LenientStringSerializer::class) val description: String = "",
    @SerialName("start_timestamp") @Serializable(with = LenientLongSerializer::class) val startTimestamp: Long = 0L,
    @SerialName("stop_timestamp") @Serializable(with = LenientLongSerializer::class) val stopTimestamp: Long = 0L,
    @SerialName("has_archive") @Serializable(with = LenientIntSerializer::class) val hasArchive: Int = 0
)
