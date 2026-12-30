package com.sintonia.iptv.data.remote.xtream

import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Low-memory, high-throughput streaming JSON parser for Xtream Codes catalogs.
 * Avoids buffering 30MB+ payloads and ~800k JsonElement AST nodes in RAM on low-memory Android TV sticks.
 */
object XtreamStreamingParser {
    private const val IO_BUFFER_BYTES = 32 * 1024

    fun parseCategories(input: InputStream): List<XtreamCategoryDto> {
        val result = ArrayList<XtreamCategoryDto>(64)
        openReader(input).use { reader ->
            requireCatalogArray(reader)
            while (reader.hasNext()) {
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Item de catálogo inválido." }
                var categoryId = ""
                var categoryName = ""
                var parentId = 0
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "category_id" -> categoryId = reader.readLenientString()
                        "category_name" -> categoryName = reader.readLenientString()
                        "parent_id" -> parentId = reader.readLenientInt()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                result.add(XtreamCategoryDto(categoryId, categoryName, parentId))
            }
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT) { "Dados inesperados após o catálogo." }
        }
        return result
    }

    inline fun parseLiveStreams(input: InputStream, onItem: (XtreamLiveStreamDto) -> Unit) {
        openReader(input).use { reader ->
            requireCatalogArray(reader)
            while (reader.hasNext()) {
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Item de catálogo inválido." }
                var num = 0
                var name = ""
                var streamType = "live"
                var streamId = 0L
                var streamIcon = ""
                var epgChannelId = ""
                var added = 0L
                var categoryId = ""
                var tvArchive = 0
                var tvArchiveDuration = 0
                var directSource = ""

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "num" -> num = reader.readLenientInt()
                        "name" -> name = reader.readLenientString()
                        "stream_type" -> streamType = reader.readLenientString("live")
                        "stream_id" -> streamId = reader.readLenientLong()
                        "stream_icon" -> streamIcon = reader.readLenientString()
                        "epg_channel_id" -> epgChannelId = reader.readLenientString()
                        "added" -> added = reader.readLenientLong()
                        "category_id" -> categoryId = reader.readLenientString()
                        "tv_archive" -> tvArchive = reader.readLenientInt()
                        "tv_archive_duration" -> tvArchiveDuration = reader.readLenientInt()
                        "direct_source" -> directSource = reader.readLenientString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                require(streamId > 0) { "Canal sem identificador." }
                onItem(
                    XtreamLiveStreamDto(
                        num = num,
                        name = name,
                        streamType = streamType,
                        streamId = streamId,
                        streamIcon = streamIcon,
                        epgChannelId = epgChannelId,
                        added = added,
                        categoryId = categoryId,
                        tvArchive = tvArchive,
                        tvArchiveDuration = tvArchiveDuration,
                        directSource = directSource
                    )
                )
            }
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT) { "Dados inesperados após o catálogo." }
        }
    }

    inline fun parseVodStreams(input: InputStream, onItem: (XtreamVodStreamDto) -> Unit) {
        openReader(input).use { reader ->
            requireCatalogArray(reader)
            while (reader.hasNext()) {
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Item de catálogo inválido." }
                var num = 0
                var name = ""
                var streamType = "movie"
                var streamId = 0L
                var streamIcon = ""
                var rating = 0.0
                var rating5Based = 0.0
                var added = 0L
                var categoryId = ""
                var containerExtension = "mp4"
                var directSource = ""

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "num" -> num = reader.readLenientInt()
                        "name" -> name = reader.readLenientString()
                        "stream_type" -> streamType = reader.readLenientString("movie")
                        "stream_id" -> streamId = reader.readLenientLong()
                        "stream_icon" -> streamIcon = reader.readLenientString()
                        "rating" -> rating = reader.readLenientDouble()
                        "rating_5based" -> rating5Based = reader.readLenientDouble()
                        "added" -> added = reader.readLenientLong()
                        "category_id" -> categoryId = reader.readLenientString()
                        "container_extension" -> containerExtension = reader.readLenientString("mp4")
                        "direct_source" -> directSource = reader.readLenientString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                require(streamId > 0) { "Filme sem identificador." }
                onItem(
                    XtreamVodStreamDto(
                        num = num,
                        name = name,
                        streamType = streamType,
                        streamId = streamId,
                        streamIcon = streamIcon,
                        rating = rating,
                        rating5Based = rating5Based,
                        added = added,
                        categoryId = categoryId,
                        containerExtension = containerExtension,
                        directSource = directSource
                    )
                )
            }
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT) { "Dados inesperados após o catálogo." }
        }
    }

    inline fun parseSeries(input: InputStream, onItem: (XtreamSeriesDto) -> Unit) {
        openReader(input).use { reader ->
            requireCatalogArray(reader)
            while (reader.hasNext()) {
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Item de catálogo inválido." }
                var num = 0
                var name = ""
                var seriesId = 0L
                var cover = ""
                var plot = ""
                var cast = ""
                var director = ""
                var genre = ""
                var releaseDate = ""
                var lastModified = 0L
                var rating = 0.0
                var rating5Based = 0.0
                var backdropPath: List<String> = emptyList()
                var youtubeTrailer = ""
                var episodeRunTime = 0
                var categoryId = ""

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "num" -> num = reader.readLenientInt()
                        "name" -> name = reader.readLenientString()
                        "series_id" -> seriesId = reader.readLenientLong()
                        "cover" -> cover = reader.readLenientString()
                        "plot" -> plot = reader.readLenientString()
                        "cast" -> cast = reader.readLenientString()
                        "director" -> director = reader.readLenientString()
                        "genre" -> genre = reader.readLenientString()
                        "releaseDate", "releasedate" -> releaseDate = reader.readLenientString()
                        "last_modified" -> lastModified = reader.readLenientLong()
                        "rating" -> rating = reader.readLenientDouble()
                        "rating_5based" -> rating5Based = reader.readLenientDouble()
                        "backdrop_path" -> backdropPath = reader.readLenientStringList()
                        "youtube_trailer" -> youtubeTrailer = reader.readLenientString()
                        "episode_run_time" -> episodeRunTime = reader.readLenientInt()
                        "category_id" -> categoryId = reader.readLenientString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                require(seriesId > 0) { "Série sem identificador." }
                onItem(
                    XtreamSeriesDto(
                        num = num,
                        name = name,
                        seriesId = seriesId,
                        cover = cover,
                        plot = plot,
                        cast = cast,
                        director = director,
                        genre = genre,
                        releaseDate = releaseDate,
                        lastModified = lastModified,
                        rating = rating,
                        rating5Based = rating5Based,
                        backdropPath = backdropPath,
                        youtubeTrailer = youtubeTrailer,
                        episodeRunTime = episodeRunTime,
                        categoryId = categoryId
                    )
                )
            }
            reader.endArray()
            require(reader.peek() == JsonToken.END_DOCUMENT) { "Dados inesperados após o catálogo." }
        }
    }

    @PublishedApi
    internal fun openReader(input: InputStream): JsonReader =
        JsonReader(BufferedReader(InputStreamReader(input, Charsets.UTF_8), IO_BUFFER_BYTES)).apply {
            isLenient = true
        }

    @PublishedApi
    internal fun requireCatalogArray(reader: JsonReader) {
        require(reader.peek() == JsonToken.BEGIN_ARRAY) { "Resposta de catálogo Xtream inválida." }
        reader.beginArray()
    }

    @PublishedApi
    internal fun JsonReader.readLenientString(default: String = ""): String = when (peek()) {
        JsonToken.STRING -> nextString()
        JsonToken.NUMBER -> nextString()
        JsonToken.BOOLEAN -> nextBoolean().toString()
        JsonToken.NULL -> {
            nextNull()
            default
        }
        else -> {
            skipValue()
            default
        }
    }

    @PublishedApi
    internal fun JsonReader.readLenientInt(default: Int = 0): Int = when (peek()) {
        JsonToken.NUMBER -> {
            val raw = nextString()
            raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: default
        }
        JsonToken.STRING -> {
            val raw = nextString().trim()
            if (raw.isEmpty()) default
            else raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: default
        }
        JsonToken.BOOLEAN -> if (nextBoolean()) 1 else 0
        JsonToken.NULL -> {
            nextNull()
            default
        }
        else -> {
            skipValue()
            default
        }
    }

    @PublishedApi
    internal fun JsonReader.readLenientLong(default: Long = 0L): Long = when (peek()) {
        JsonToken.NUMBER -> {
            val raw = nextString()
            raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong() ?: default
        }
        JsonToken.STRING -> {
            val raw = nextString().trim()
            if (raw.isEmpty()) default
            else raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong() ?: default
        }
        JsonToken.BOOLEAN -> if (nextBoolean()) 1L else 0L
        JsonToken.NULL -> {
            nextNull()
            default
        }
        else -> {
            skipValue()
            default
        }
    }

    @PublishedApi
    internal fun JsonReader.readLenientDouble(default: Double = 0.0): Double = when (peek()) {
        JsonToken.NUMBER -> nextDouble()
        JsonToken.STRING -> {
            val raw = nextString().trim()
            if (raw.isEmpty()) default
            else raw.toDoubleOrNull() ?: raw.replace(',', '.').toDoubleOrNull() ?: default
        }
        JsonToken.NULL -> {
            nextNull()
            default
        }
        else -> {
            skipValue()
            default
        }
    }

    @PublishedApi
    internal fun JsonReader.readLenientStringList(): List<String> = when (peek()) {
        JsonToken.BEGIN_ARRAY -> {
            val list = ArrayList<String>(2)
            beginArray()
            while (hasNext()) {
                val s = readLenientString()
                if (s.isNotBlank()) list.add(s)
            }
            endArray()
            list
        }
        JsonToken.STRING, JsonToken.NUMBER -> {
            val s = readLenientString()
            if (s.isNotBlank()) listOf(s) else emptyList()
        }
        JsonToken.NULL -> {
            nextNull()
            emptyList()
        }
        else -> {
            skipValue()
            emptyList()
        }
    }
}
