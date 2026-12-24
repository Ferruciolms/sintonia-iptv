package com.sintonia.iptv.sync.lan

import com.sintonia.iptv.data.local.ProviderEntity
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object LanSyncConstants {
    const val SERVICE_TYPE = "_sintonia._tcp."
    const val PROTOCOL_VERSION = 1
    const val HEADER_DEVICE_ID = "X-Sintonia-Device"
    const val HEADER_SIGNATURE = "X-Sintonia-Signature"
}

@Serializable
data class LanPingResponse(
    val deviceId: String,
    val deviceName: String,
    val protocolVersion: Int = LanSyncConstants.PROTOCOL_VERSION
)

@Serializable
data class LanPairRequest(
    val deviceId: String,
    val deviceName: String,
    val pin: String
)

@Serializable
data class LanPairResponse(
    val deviceId: String,
    val deviceName: String,
    val sharedSecret: String
)

@Serializable
data class SyncProfileDto(
    val uuid: String,
    val name: String,
    val avatarKey: String = "default",
    val isKids: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncFavoriteDto(
    val providerFingerprint: String,
    val profileUuid: String,
    val contentType: String,
    val contentId: Long,
    val addedAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncWatchlistDto(
    val providerFingerprint: String,
    val profileUuid: String,
    val contentType: String,
    val contentId: Long,
    val addedAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncCollectionDto(
    val uuid: String,
    val profileUuid: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncCollectionItemDto(
    val collectionUuid: String,
    val providerFingerprint: String,
    val contentType: String,
    val contentId: Long,
    val sortOrder: Int = 0,
    val updatedAt: Long,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncHistoryDto(
    val providerFingerprint: String,
    val profileUuid: String,
    val contentType: String,
    val contentId: Long,
    val parentSeriesId: Long = 0L,
    val title: String = "",
    val posterUrl: String = "",
    val categoryId: String = "",
    val genre: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastWatchedAt: Long = 0L,
    val watchCount: Int = 1,
    val totalWatchMs: Long = 0L,
    val isCompleted: Boolean = false,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)

@Serializable
data class SyncCategoryPrefDto(
    val providerFingerprint: String,
    val profileUuid: String,
    val contentType: String,
    val categoryId: String,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val customOrder: Int = Int.MAX_VALUE,
    val isLocked: Boolean = false,
    val updatedAt: Long = 0L
)

@Serializable
data class LanSyncPayload(
    val deviceId: String,
    val deviceName: String,
    val sentAtMs: Long = System.currentTimeMillis(),
    val profiles: List<SyncProfileDto> = emptyList(),
    val favorites: List<SyncFavoriteDto> = emptyList(),
    val watchlist: List<SyncWatchlistDto> = emptyList(),
    val collections: List<SyncCollectionDto> = emptyList(),
    val collectionItems: List<SyncCollectionItemDto> = emptyList(),
    val watchHistory: List<SyncHistoryDto> = emptyList(),
    val categoryPreferences: List<SyncCategoryPrefDto> = emptyList()
)

object ProviderFingerprint {
    fun compute(provider: ProviderEntity): String {
        val seed = "${provider.type}|${provider.serverUrl.trim().trimEnd('/').lowercase()}|${provider.username.trim().lowercase()}|${provider.m3uUrl.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}

object LanHmacAuth {
    private val random = SecureRandom()

    fun generatePairingPin(): String =
        (100_000 + random.nextInt(900_000)).toString()

    fun generateSharedSecret(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun sign(body: ByteArray, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(body).joinToString("") { "%02x".format(it) }
    }

    fun verify(body: ByteArray, secret: String, providedSignature: String?): Boolean {
        if (providedSignature.isNullOrBlank() || secret.isBlank()) return false
        val expected = sign(body, secret)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            providedSignature.trim().lowercase().toByteArray(Charsets.UTF_8)
        )
    }
}
