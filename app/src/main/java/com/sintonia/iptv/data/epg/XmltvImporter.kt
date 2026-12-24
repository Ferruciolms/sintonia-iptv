package com.sintonia.iptv.data.epg

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

data class XmltvProgram(
    val channelId: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val title: String,
    val description: String,
    val category: String
)

data class XmltvImportStats(
    val channelDisplayNames: Map<String, String>,
    val totalImported: Int,
    val totalSkippedOutsideWindow: Int
)

object XmltvImporter {
    const val DEFAULT_BATCH_SIZE = 2_000
    const val RETENTION_PAST_MS = 3L * 24 * 60 * 60 * 1000L
    const val RETENTION_FUTURE_MS = 7L * 24 * 60 * 60 * 1000L

    /**
     * Streams an XMLTV payload (plain XML or GZIP) with constant memory overhead.
     * Invokes [onBatch] every [batchSize] parsed programs that overlap the retention window.
     */
    fun importStream(
        rawStream: InputStream,
        nowEpochMs: Long = System.currentTimeMillis(),
        pastWindowMs: Long = RETENTION_PAST_MS,
        futureWindowMs: Long = RETENTION_FUTURE_MS,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: (List<XmltvProgram>) -> Unit
    ): XmltvImportStats = kotlinx.coroutines.runBlocking {
        importStreamSuspend(rawStream, nowEpochMs, pastWindowMs, futureWindowMs, batchSize) { onBatch(it) }
    }

    suspend fun importStreamSuspend(
        rawStream: InputStream,
        nowEpochMs: Long = System.currentTimeMillis(),
        pastWindowMs: Long = RETENTION_PAST_MS,
        futureWindowMs: Long = RETENTION_FUTURE_MS,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: suspend (List<XmltvProgram>) -> Unit
    ): XmltvImportStats {
        val stream = unwrapGzipIfNeeded(rawStream)
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")

        val windowStart = nowEpochMs - pastWindowMs
        val windowEnd = nowEpochMs + futureWindowMs

        // normalized display-name -> xmltv channel id
        val nameToChannelId = LinkedHashMap<String, String>()
        val batch = ArrayList<XmltvProgram>(batchSize)
        val textBuffer = StringBuilder(256)
        var imported = 0
        var skipped = 0

        var inChannel = false
        var currentChannelId = ""

        var inProgramme = false
        var skipProgrammeBody = false
        var progChannel = ""
        var progStart: Long? = null
        var progEnd: Long? = null
        var progTitle = ""
        var progDesc = ""
        var progCategory = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "channel" -> {
                            inChannel = true
                            currentChannelId = parser.getAttributeValue(null, "id").orEmpty().trim()
                        }
                        "display-name" -> if (inChannel && currentChannelId.isNotEmpty()) {
                            val displayName = readTextSafely(parser, textBuffer)
                            val normalized = ChannelNameNormalizer.normalize(displayName)
                            if (normalized.isNotEmpty() && !nameToChannelId.containsKey(normalized)) {
                                nameToChannelId[normalized] = currentChannelId
                            }
                        }
                        "programme" -> {
                            inProgramme = true
                            progChannel = parser.getAttributeValue(null, "channel").orEmpty().trim()
                            val start = XmltvDateParser.parseToEpochMillis(parser.getAttributeValue(null, "start"))
                            val end = XmltvDateParser.parseToEpochMillis(parser.getAttributeValue(null, "stop"))
                                ?: start?.plus(30 * 60 * 1000L)
                            progStart = start
                            progEnd = end
                            progTitle = ""
                            progDesc = ""
                            progCategory = ""
                            // Fast-skip title/desc/category text allocation for out-of-window programmes
                            val validTimes = progChannel.isNotEmpty() && start != null && end != null && end > start
                            if (!validTimes) {
                                skipProgrammeBody = true
                            } else if (end!! < windowStart || start!! > windowEnd) {
                                skipProgrammeBody = true
                                skipped++
                            } else {
                                skipProgrammeBody = false
                            }
                        }
                        "title" -> if (inProgramme && !skipProgrammeBody && progTitle.isEmpty()) {
                            progTitle = readTextSafely(parser, textBuffer).trim()
                        }
                        "desc" -> if (inProgramme && !skipProgrammeBody && progDesc.isEmpty()) {
                            progDesc = readTextSafely(parser, textBuffer).trim()
                        }
                        "category" -> if (inProgramme && !skipProgrammeBody && progCategory.isEmpty()) {
                            progCategory = readTextSafely(parser, textBuffer).trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "channel" -> {
                            inChannel = false
                            currentChannelId = ""
                        }
                        "programme" -> {
                            if (inProgramme && !skipProgrammeBody) {
                                val start = progStart
                                val end = progEnd
                                if (start != null && end != null) {
                                    batch.add(
                                        XmltvProgram(
                                            channelId = progChannel,
                                            startEpochMs = start,
                                            endEpochMs = end,
                                            title = progTitle.ifBlank { "Sem título" },
                                            description = progDesc,
                                            category = progCategory
                                        )
                                    )
                                    imported++
                                    if (batch.size >= batchSize) {
                                        onBatch(ArrayList(batch))
                                        batch.clear()
                                    }
                                }
                            }
                            inProgramme = false
                            skipProgrammeBody = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (batch.isNotEmpty()) {
            onBatch(ArrayList(batch))
            batch.clear()
        }

        return XmltvImportStats(
            channelDisplayNames = nameToChannelId,
            totalImported = imported,
            totalSkippedOutsideWindow = skipped
        )
    }

    private fun readTextSafely(parser: XmlPullParser, sb: StringBuilder): String {
        sb.setLength(0)
        var event = parser.next()
        while (event != XmlPullParser.END_TAG && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) {
                sb.append(parser.text)
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private fun unwrapGzipIfNeeded(raw: InputStream): InputStream {
        val buffered = if (raw.markSupported()) raw else BufferedInputStream(raw, 32 * 1024)
        buffered.mark(2)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        return if (b1 == 0x1F && b2 == 0x8B) GZIPInputStream(buffered, 32 * 1024) else buffered
    }
}
