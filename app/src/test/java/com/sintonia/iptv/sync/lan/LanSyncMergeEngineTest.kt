package com.sintonia.iptv.sync.lan

import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.local.FavoriteEntity
import com.sintonia.iptv.data.local.ProviderEntity
import com.sintonia.iptv.data.local.ProviderType
import com.sintonia.iptv.data.local.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanSyncMergeEngineTest {

    @Test
    fun `provider fingerprint matches across devices with different local provider ids`() {
        val tvProvider = ProviderEntity(id = 1L, name = "TV", type = ProviderType.XTREAM, serverUrl = "http://srv.local:8080/", username = "lucas")
        val phoneProvider = ProviderEntity(id = 9L, name = "Celular", type = ProviderType.XTREAM, serverUrl = "http://SRV.LOCAL:8080", username = "LUCAS")

        assertEquals(ProviderFingerprint.compute(tvProvider), ProviderFingerprint.compute(phoneProvider))
    }

    @Test
    fun `favorite merge obeys LWW and propagates delete tombstones`() {
        val local = FavoriteEntity(
            providerId = 1L,
            contentType = ContentType.MOVIE,
            contentId = 500L,
            addedAt = 1000L,
            profileId = 1L,
            updatedAt = 1000L,
            isDeleted = false
        )
        val staleRemote = SyncFavoriteDto("fp", "p1", ContentType.MOVIE, 500L, 900L, updatedAt = 900L, isDeleted = true)
        assertNull(LanSyncMergeEngine.mergeFavorite(local, staleRemote, 1L, 1L))

        val newerDelete = SyncFavoriteDto("fp", "p1", ContentType.MOVIE, 500L, 1000L, updatedAt = 2000L, isDeleted = true)
        val merged = LanSyncMergeEngine.mergeFavorite(local, newerDelete, 1L, 1L)
        assertNotNull(merged)
        assertTrue(merged!!.isDeleted)
        assertEquals(2000L, merged.updatedAt)
    }

    @Test
    fun `watch history merge picks newer playback progress and keeps max watchCount`() {
        val local = WatchHistoryEntity(
            providerId = 1L,
            contentType = ContentType.MOVIE,
            contentId = 500L,
            positionMs = 15_000L,
            durationMs = 120_000L,
            lastWatchedAt = 5_000L,
            watchCount = 3,
            totalWatchMs = 40_000L,
            profileId = 1L,
            updatedAt = 5_000L
        )
        val remoteNewer = SyncHistoryDto(
            providerFingerprint = "fp",
            profileUuid = "p1",
            contentType = ContentType.MOVIE,
            contentId = 500L,
            positionMs = 75_000L,
            durationMs = 120_000L,
            lastWatchedAt = 9_000L,
            watchCount = 2,
            totalWatchMs = 80_000L,
            isCompleted = false,
            updatedAt = 9_000L
        )
        val deleted = local.copy(isDeleted = true, updatedAt = 10_000L)
        assertNull(LanSyncMergeEngine.mergeHistory(deleted, remoteNewer, 1L, 1L))
        val tiedDeletion = remoteNewer.copy(isDeleted = true)
        assertTrue(LanSyncMergeEngine.mergeHistory(local.copy(updatedAt = 9_000L), tiedDeletion, 1L, 1L)!!.isDeleted)
        val merged = LanSyncMergeEngine.mergeHistory(local, remoteNewer, 1L, 1L)
        assertNotNull(merged)
        assertEquals(75_000L, merged!!.positionMs)
        assertEquals(3, merged.watchCount)
        assertEquals(80_000L, merged.totalWatchMs)
    }
}
