package com.sintonia.iptv.sync.lan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class LanSyncServerLoopbackTest {

    @Test
    fun `pairs over loopback HTTP validates PIN enforces HMAC and exchanges payloads`() {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val secrets = ConcurrentHashMap<String, String>()
        val validPin = "482910"

        val server = LanSyncServer(
            deviceId = "tv-device-1",
            deviceName = "Android TV",
            json = json,
            validatePairingPin = { it == validPin },
            onPeerPaired = { peerId, _, secret, _ -> secrets[peerId] = secret },
            getPeerSecret = { peerId -> secrets[peerId] },
            onExchangePayload = { incoming ->
                LanSyncPayload(
                    deviceId = "tv-device-1",
                    deviceName = "Android TV",
                    profiles = listOf(SyncProfileDto("p-tv", "Sala", updatedAt = 5000L)) + incoming.profiles
                )
            }
        )

        val port = server.start(0)
        val client = OkHttpClient()

        try {
            // 1. Ping
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/sync/ping").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val ping = json.decodeFromString<LanPingResponse>(resp.body!!.string())
                assertEquals("tv-device-1", ping.deviceId)
            }

            // 2. Pair with wrong PIN -> 403
            val badPairBody = json.encodeToString(LanPairRequest("phone-1", "Pixel", "000000"))
                .toRequestBody("application/json".toMediaType())
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/sync/pair").post(badPairBody).build()).execute().use { resp ->
                assertEquals(403, resp.code)
            }

            // 3. Pair with valid PIN -> 200 + shared secret
            val goodPairBody = json.encodeToString(LanPairRequest("phone-1", "Pixel", validPin))
                .toRequestBody("application/json".toMediaType())
            val sharedSecret = client.newCall(Request.Builder().url("http://127.0.0.1:$port/sync/pair").post(goodPairBody).build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val parsed = json.decodeFromString<LanPairResponse>(resp.body!!.string())
                assertEquals("tv-device-1", parsed.deviceId)
                assertTrue(parsed.sharedSecret.length >= 32)
                parsed.sharedSecret
            }

            // 4. Exchange with bad signature -> 401
            val payloadBytes = json.encodeToString(
                LanSyncPayload(
                    deviceId = "phone-1",
                    deviceName = "Pixel",
                    profiles = listOf(SyncProfileDto("p-phone", "Lucas", updatedAt = 4000L))
                )
            ).toByteArray(Charsets.UTF_8)

            client.newCall(
                Request.Builder()
                    .url("http://127.0.0.1:$port/sync/exchange")
                    .header(LanSyncConstants.HEADER_DEVICE_ID, "phone-1")
                    .header(LanSyncConstants.HEADER_SIGNATURE, "deadbeef")
                    .post(payloadBytes.toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute().use { resp ->
                assertEquals(401, resp.code)
            }

            // 5. Exchange with valid HMAC signature -> 200 + signed response payload
            val sig = LanHmacAuth.sign(payloadBytes, sharedSecret)
            client.newCall(
                Request.Builder()
                    .url("http://127.0.0.1:$port/sync/exchange")
                    .header(LanSyncConstants.HEADER_DEVICE_ID, "phone-1")
                    .header(LanSyncConstants.HEADER_SIGNATURE, sig)
                    .post(payloadBytes.toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val respBytes = resp.body!!.bytes()
                val respSig = resp.header(LanSyncConstants.HEADER_SIGNATURE)
                assertTrue(LanHmacAuth.verify(respBytes, sharedSecret, respSig))
                val remotePayload = json.decodeFromString<LanSyncPayload>(respBytes.toString(Charsets.UTF_8))
                assertEquals(2, remotePayload.profiles.size)
            }
        } finally {
            server.stop()
        }
    }
}
