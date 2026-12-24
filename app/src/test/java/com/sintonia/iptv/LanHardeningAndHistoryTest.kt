package com.sintonia.iptv

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sintonia.iptv.data.local.ChannelEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.MovieEntity
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.repository.UserStateRepository
import com.sintonia.iptv.sync.lan.LanHmacAuth
import com.sintonia.iptv.sync.lan.LanHostFormatter
import com.sintonia.iptv.sync.lan.LanSyncConstants
import com.sintonia.iptv.sync.lan.LanSyncPayload
import com.sintonia.iptv.sync.lan.LanSyncServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LanHardeningAndHistoryTest {

    private lateinit var db: SintoniaDatabase
    private lateinit var userStateRepository: UserStateRepository

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            SintoniaDatabase::class.java
        ).allowMainThreadQueries().build()
        userStateRepository = UserStateRepository(db.userStateDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun lanHostFormatterSanitizesIpv4AndIpv6WithZone() {
        assertEquals("192.168.1.45", LanHostFormatter.sanitizeHost(" 192.168.1.45 "))
        assertEquals("fe80::1234:abcd", LanHostFormatter.sanitizeHost("fe80::1234:abcd%wlan0"))
        assertEquals("http://192.168.1.45:8080/sync/pair", LanHostFormatter.buildHttpUrl("192.168.1.45", 8080, "/sync/pair"))
        assertEquals("http://[fe80::1234:abcd]:8080/sync/pair", LanHostFormatter.buildHttpUrl("fe80::1234:abcd%wlan0", 8080, "/sync/pair"))
    }

    @Test
    fun lanSyncServerSurvivesHandlerExceptionWithoutCrashing() {
        val json = Json { ignoreUnknownKeys = true }
        val secret = "supersecretkey1234567890"
        val server = LanSyncServer(
            deviceId = "tv-1",
            deviceName = "Fire Stick",
            json = json,
            validatePairingPin = { false },
            onPeerPaired = { _, _, _, _ -> },
            getPeerSecret = { secret },
            onExchangePayload = { throw IllegalStateException("Simulated DB failure") }
        )
        val port = server.start(0)
        try {
            val client = OkHttpClient()
            val payloadBytes = json.encodeToString(LanSyncPayload("phone-1", "Pixel")).toByteArray(Charsets.UTF_8)
            val sig = LanHmacAuth.sign(payloadBytes, secret)
            val failingReq = Request.Builder()
                .url(LanHostFormatter.buildHttpUrl("127.0.0.1", port, "/sync/exchange"))
                .header(LanSyncConstants.HEADER_DEVICE_ID, "phone-1")
                .header(LanSyncConstants.HEADER_SIGNATURE, sig)
                .post(payloadBytes.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(failingReq).execute().use { resp ->
                assertEquals(500, resp.code)
            }

            // Server must still be alive and responding to /sync/ping
            val pingReq = Request.Builder()
                .url(LanHostFormatter.buildHttpUrl("127.0.0.1", port, "/sync/ping"))
                .get()
                .build()
            client.newCall(pingReq).execute().use { resp ->
                assertEquals(200, resp.code)
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun watchHistoryExcludesFavoritesForLiveAndSoftDeletesOnClear() = runBlocking {
        val pid = 1L
        val profId = DefaultIds.DEFAULT_PROFILE_ID

        db.catalogDao().upsertChannels(
            listOf(
                ChannelEntity(pid, 10L, 1, "Globo HD", "", "cat1", "", "globo", false, 0),
                ChannelEntity(pid, 20L, 2, "Band HD", "", "cat1", "", "band", false, 0),
                ChannelEntity(pid, 30L, 3, "SBT HD", "", "cat1", "", "sbt", false, 0)
            )
        )
        db.catalogDao().upsertMovies(
            listOf(
                MovieEntity(pid, 100L, "Filme A", "", "", "m1", detailsLoaded = true, plot = "Plot A"),
                MovieEntity(pid, 200L, "Filme B", "", "", "m1", detailsLoaded = false)
            )
        )

        assertEquals(3, db.catalogDao().countChannels(pid))
        assertEquals(2, db.catalogDao().countMovies(pid))
        val loadedDetails = db.catalogDao().getLoadedMovieDetails(pid)
        assertEquals(1, loadedDetails.size)
        assertEquals(100L, loadedDetails.first().streamId)
        assertEquals("Plot A", loadedDetails.first().plot)

        // Favorite channel 10, watch 10, 20, 30
        userStateRepository.toggleFavorite(pid, ContentType.LIVE, 10L, profId)
        userStateRepository.recordProgress(pid, ContentType.LIVE, 10L, 0L, "Globo HD", "", "cat1", "", 0L, 0L, 5_000L, true, profId)
        Thread.sleep(5)
        userStateRepository.recordProgress(pid, ContentType.LIVE, 20L, 0L, "Band HD", "", "cat1", "", 0L, 0L, 5_000L, true, profId)
        Thread.sleep(5)
        userStateRepository.recordProgress(pid, ContentType.LIVE, 30L, 0L, "SBT HD", "", "cat1", "", 0L, 0L, 5_000L, true, profId)

        val favIds = userStateRepository.observeFavorites(pid, profId).first().map { it.contentId }.toSet()
        val history = userStateRepository.observeHistory(pid, profId).first()
        val nonFavChannelHistoryIds = history
            .filter { it.contentType == ContentType.LIVE && it.contentId !in favIds }
            .map { it.contentId }

        // Most recent non-favorite channel first (30, then 20; 10 is excluded because it's a favorite)
        assertEquals(listOf(30L, 20L), nonFavChannelHistoryIds)

        // Clear history must soft-delete (empty active list, tombstones kept for LAN sync)
        userStateRepository.clearHistory(pid, profId)
        assertTrue(userStateRepository.observeHistory(pid, profId).first().isEmpty())
        val allIncludingDeleted = db.userStateDao().getAllHistoryIncludingDeleted()
        assertEquals(3, allIncludingDeleted.size)
        assertTrue(allIncludingDeleted.all { it.isDeleted })
    }
}
