package com.sintonia.iptv.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.remote.xtream.XtreamApi
import com.sintonia.iptv.data.security.SecretCipher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class XtreamSyncIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var db: SintoniaDatabase
    private lateinit var syncRepository: SyncRepository
    private lateinit var searchRepository: SearchRepository
    private var removeSecondChannel = false

    private val fakeCipher = object : SecretCipher {
        override fun encrypt(plainText: String): String = plainText
        override fun decrypt(cipherText: String): String = cipherText
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        val now = Instant.now()
        val fmt = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
        val startStr = "${fmt.format(now.minusSeconds(1800))} +0000"
        val stopStr = "${fmt.format(now.plusSeconds(1800))} +0000"

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("xmltv.php") -> MockResponse().setBody(
                        """
                        <tv>
                          <channel id="globo.xmltv"><display-name>Globo SP</display-name></channel>
                          <programme start="$startStr" stop="$stopStr" channel="globo.xmltv">
                            <title>Telejornal Ao Vivo</title>
                            <desc>Edição especial</desc>
                          </programme>
                        </tv>
                        """.trimIndent()
                    )
                    path.contains("action=get_live_categories") ->
                        MockResponse().setBody("""[{"category_id":"1","category_name":"Abertos"}]""")
                    path.contains("action=get_live_streams") -> {
                        val body = if (removeSecondChannel) {
                            """[{"num":1,"name":"Globo SP FHD","stream_id":101,"epg_channel_id":"","category_id":"1","tv_archive":1,"tv_archive_duration":3}]"""
                        } else {
                            """[
                                {"num":1,"name":"Globo SP FHD","stream_id":101,"epg_channel_id":"","category_id":"1","tv_archive":1,"tv_archive_duration":3},
                                {"num":2,"name":"Canal Removido","stream_id":102,"epg_channel_id":"","category_id":"1","tv_archive":0,"tv_archive_duration":0}
                            ]"""
                        }
                        MockResponse().setBody(body)
                    }
                    path.contains("action=get_vod_categories") ->
                        MockResponse().setBody("""[{"category_id":"10","category_name":"Ficção"}]""")
                    path.contains("action=get_vod_streams") ->
                        MockResponse().setBody("""[{"stream_id":500,"name":"Interestelar","category_id":"10","container_extension":"mp4","rating":"8.7","added":"1700000000"}]""")
                    path.contains("action=get_series_categories") ->
                        MockResponse().setBody("""[{"category_id":"20","category_name":"Suspense"}]""")
                    path.contains("action=get_series") ->
                        MockResponse().setBody("""[{"series_id":800,"name":"Dark","category_id":"20","rating":"9.0","last_modified":"1700000500"}]""")
                    else -> MockResponse().setBody(
                        """{"user_info":{"username":"u","status":"Active","auth":1,"exp_date":"1900000000","max_connections":"2"},"server_info":{"timezone":"America/Sao_Paulo"}}"""
                    )
                }
            }
        }
        server.start()

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SintoniaDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(XtreamApi::class.java)

        syncRepository = SyncRepository(
            db = db,
            providerDao = db.providerDao(),
            catalogDao = db.catalogDao(),
            epgDao = db.epgDao(),
            userStateDao = db.userStateDao(),
            searchDao = db.searchDao(),
            curationDao = db.curationDao(),
            xtreamApi = api,
            cipher = fakeCipher
        )
        searchRepository = SearchRepository(db.searchDao())
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun syncsFullXtreamCatalogEpgFuzzyMatchFtsSearchAndIncrementalDelete() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val pid = db.providerDao().insert(
            ProviderEntity(
                name = "Teste",
                type = ProviderType.XTREAM,
                serverUrl = baseUrl,
                username = "u",
                encryptedPassword = "p"
            )
        )
        // User marks channel 101 as favorite before sync
        db.userStateDao().addFavorite(FavoriteEntity(pid, ContentType.LIVE, 101L))

        val firstSync = syncRepository.syncProvider(pid, includeEpg = true)
        assertTrue("Expected sync success: ${firstSync.exceptionOrNull()}", firstSync.isSuccess)
        val summary = firstSync.getOrThrow()
        assertEquals(2, summary.liveCount)
        assertEquals(1, summary.movieCount)
        assertEquals(1, summary.seriesCount)
        assertEquals(1, summary.programCount)

        // Normalized channel name matched "Globo SP FHD" -> "globo.xmltv"
        val ch101 = db.catalogDao().getChannel(pid, 101L)!!
        assertEquals("globo.xmltv", ch101.epgChannelId)
        assertTrue(ch101.hasCatchup)

        // FTS4 search finds the movie
        val searchHits = searchRepository.search(pid, "Interes")
        assertEquals(1, searchHits.size)
        assertEquals(500L, searchHits[0].contentId)

        // Incremental re-sync removes channel 102 while preserving favorites
        removeSecondChannel = true
        val secondSync = syncRepository.syncProvider(pid, includeEpg = false)
        assertTrue(secondSync.isSuccess)
        assertEquals(1, db.catalogDao().getChannels(pid).size)
        assertEquals(1, db.userStateDao().getFavorites(pid).size)
    }
}
