package com.sintonia.iptv.data.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XmltvImporterTest {

    @Test
    fun parsesXmltvDatesWithOffsets() {
        val brt = XmltvDateParser.parseToEpochMillis("20261222110000 -0300")
        val utc = Instant.parse("2026-12-22T14:00:00Z").toEpochMilli()
        assertEquals(utc, brt)

        val plainUtc = XmltvDateParser.parseToEpochMillis("20261222140000")
        assertEquals(utc, plainUtc)
    }

    @Test
    fun normalizesChannelNamesForFuzzyMatch() {
        assertEquals("globo", ChannelNameNormalizer.normalize("Glóbo SP FHD 4K"))
        assertEquals("sportv 2", ChannelNameNormalizer.normalize("SporTV 2 HD BR"))
    }

    @Test
    fun importsGzipXmltvAndFiltersRetentionWindow() {
        val nowMs = Instant.parse("2026-12-22T12:00:00Z").toEpochMilli()
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="globo.br">
                <display-name>Globo SP FHD</display-name>
              </channel>
              <programme start="20261222090000 -0300" stop="20261222100000 -0300" channel="globo.br">
                <title>Jornal Hoje</title>
                <desc>Notícias do dia</desc>
                <category>Jornalismo</category>
              </programme>
              <programme start="20261201090000 -0300" stop="20261201100000 -0300" channel="globo.br">
                <title>Muito Antigo</title>
              </programme>
            </tv>
        """.trimIndent()

        val gzBytes = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
            bos.toByteArray()
        }

        val imported = mutableListOf<XmltvProgram>()
        val stats = XmltvImporter.importStream(
            rawStream = gzBytes.inputStream(),
            nowEpochMs = nowMs
        ) { batch -> imported += batch }

        assertEquals(1, stats.totalImported)
        assertEquals(1, stats.totalSkippedOutsideWindow)
        assertEquals("globo.br", stats.channelDisplayNames["globo"])
        assertEquals("Jornal Hoje", imported[0].title)
        assertEquals("Jornalismo", imported[0].category)
    }

    @Test
    fun streamsFiftyThousandProgrammesQuicklyInBatches() {
        val nowMs = Instant.parse("2026-12-22T12:00:00Z").toEpochMilli()
        val sb = StringBuilder(4_000_000)
        sb.append("<tv>")
        for (i in 0 until 50_000) {
            val ch = "ch_${i % 200}"
            sb.append("""<programme start="20261222120000 +0000" stop="20261222130000 +0000" channel="$ch"><title>Prog $i</title></programme>""")
        }
        sb.append("</tv>")

        var batchCount = 0
        var total = 0
        val startNano = System.nanoTime()
        val stats = XmltvImporter.importStream(
            rawStream = sb.toString().byteInputStream(),
            nowEpochMs = nowMs,
            batchSize = 2_000
        ) { batch ->
            batchCount++
            total += batch.size
        }
        val elapsedMs = (System.nanoTime() - startNano) / 1_000_000L

        assertEquals(50_000, stats.totalImported)
        assertEquals(50_000, total)
        assertEquals(25, batchCount)
        assertTrue("Expected < 15s for 50k programmes, took ${elapsedMs}ms", elapsedMs < 15_000L)
    }
}
