package com.sintonia.iptv.sync.lan

import android.os.Build
import com.sintonia.iptv.data.local.LanPairedPeerEntity
import com.sintonia.iptv.data.local.LanPeerDao
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.security.SecretCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class LanSyncRuntimeState(
    val isRunning: Boolean = false,
    val listeningPort: Int = 0,
    val activePairingPin: String? = null,
    val pairingPinExpiresAtMs: Long = 0L,
    val statusMessage: String? = null,
    val isSyncing: Boolean = false
)

@Singleton
class LanSyncManager @Inject constructor(
    private val preferences: AppPreferences,
    private val lanPeerDao: LanPeerDao,
    private val lanSyncRepository: LanSyncRepository,
    private val nsdDiscovery: LanNsdDiscovery,
    private val cipher: SecretCipher,
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: LanSyncServer? = null

    private val _runtimeState = MutableStateFlow(LanSyncRuntimeState())
    val runtimeState: StateFlow<LanSyncRuntimeState> = _runtimeState.asStateFlow()

    val discoveredPeers: StateFlow<List<DiscoveredLanPeer>> = nsdDiscovery.discoveredPeers

    fun observePairedPeers(): Flow<List<LanPairedPeerEntity>> = lanPeerDao.observePeers()

    fun deviceDisplayName(): String =
        listOfNotNull(Build.MANUFACTURER?.takeIf { it.isNotBlank() }, Build.MODEL?.takeIf { it.isNotBlank() })
            .joinToString(" ")
            .ifBlank { "Dispositivo Android" }

    fun ensureStartedIfEnabled() {
        scope.launch {
            if (preferences.settings.first().lanSyncEnabled) {
                startInternal()
            }
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        preferences.setLanSyncEnabled(enabled)
        if (enabled) startInternal() else stopInternal()
    }

    fun generatePairingPin(): String {
        val pin = LanHmacAuth.generatePairingPin()
        val expires = System.currentTimeMillis() + 5 * 60_000L
        _runtimeState.update {
            it.copy(
                activePairingPin = pin,
                pairingPinExpiresAtMs = expires,
                statusMessage = "Código válido por 5 minutos."
            )
        }
        return pin
    }

    suspend fun pairWithDiscoveredPeer(peer: DiscoveredLanPeer, pin: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val deviceId = preferences.getOrCreateDeviceId()
                val reqObj = LanPairRequest(
                    deviceId = deviceId,
                    deviceName = deviceDisplayName(),
                    pin = pin.trim()
                )
                val bodyBytes = json.encodeToString(reqObj).toByteArray(Charsets.UTF_8)
                val req = Request.Builder()
                    .url(LanHostFormatter.buildHttpUrl(peer.host, peer.port, "/sync/pair"))
                    .post(bodyBytes.toRequestBody("application/json".toMediaType()))
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Pareamento recusado (${resp.code}): PIN incorreto ou expirado.")
                    }
                    val parsed = json.decodeFromString<LanPairResponse>(raw)
                    lanPeerDao.upsertPeer(
                        LanPairedPeerEntity(
                            deviceId = parsed.deviceId,
                            deviceName = parsed.deviceName,
                            sharedSecretEncrypted = cipher.encrypt(parsed.sharedSecret),
                            lastHost = peer.host,
                            lastPort = peer.port,
                            pairedAt = System.currentTimeMillis()
                        )
                    )
                }
                _runtimeState.update { it.copy(statusMessage = "Pareado com ${peer.deviceName}!") }
                syncWithDeviceId(peer.deviceId)
                Unit
            }.onFailure { err ->
                _runtimeState.update { it.copy(statusMessage = err.message ?: "Erro ao parear.") }
            }
        }

    suspend fun unpairPeer(deviceId: String) {
        lanPeerDao.deletePeer(deviceId)
    }

    suspend fun syncWithDeviceId(peerDeviceId: String): Result<LanMergeResult> = withContext(Dispatchers.IO) {
        runCatching {
            _runtimeState.update { it.copy(isSyncing = true, statusMessage = "Sincronizando na rede local…") }
            val peer = lanPeerDao.getPeer(peerDeviceId) ?: error("Dispositivo não pareado.")
            val live = discoveredPeers.value.firstOrNull { it.deviceId == peerDeviceId }
            val host = live?.host ?: peer.lastHost
            val port = live?.port ?: peer.lastPort
            require(host.isNotBlank() && port > 0) { "Dispositivo offline no Wi-Fi local." }

            val myId = preferences.getOrCreateDeviceId()
            val secret = cipher.decrypt(peer.sharedSecretEncrypted)
            check(secret.isNotBlank()) { "Não foi possível ler a chave. Pareie o dispositivo novamente." }
            val outgoing = lanSyncRepository.exportPayload(myId, deviceDisplayName())
            val bodyBytes = json.encodeToString(outgoing).toByteArray(Charsets.UTF_8)
            val sig = LanHmacAuth.sign(bodyBytes, secret)

            val req = Request.Builder()
                .url(LanHostFormatter.buildHttpUrl(host, port, "/sync/exchange"))
                .header(LanSyncConstants.HEADER_DEVICE_ID, myId)
                .header(LanSyncConstants.HEADER_SIGNATURE, sig)
                .post(bodyBytes.toRequestBody("application/json".toMediaType()))
                .build()

            val result = okHttpClient.newCall(req).execute().use { resp ->
                val respBytes = resp.body?.bytes() ?: ByteArray(0)
                if (!resp.isSuccessful) {
                    error("Falha ao sincronizar com ${peer.deviceName} (HTTP ${resp.code}).")
                }
                val respSig = resp.header(LanSyncConstants.HEADER_SIGNATURE)
                if (!LanHmacAuth.verify(respBytes, secret, respSig)) {
                    error("Resposta rejeitada: assinatura HMAC inválida.")
                }
                val remotePayload = json.decodeFromString<LanSyncPayload>(respBytes.toString(Charsets.UTF_8))
                check(remotePayload.deviceId == peer.deviceId) { "Dispositivo diferente do pareado." }
                lanSyncRepository.applyRemotePayload(remotePayload)
            }

            lanPeerDao.upsertPeer(
                peer.copy(
                    lastHost = host,
                    lastPort = port,
                    lastSyncedMs = System.currentTimeMillis()
                )
            )
            _runtimeState.update {
                it.copy(
                    isSyncing = false,
                    statusMessage = "Sincronizado com ${peer.deviceName} (${result.totalChanges} atualização(ões))."
                )
            }
            result
        }.onFailure { err ->
            _runtimeState.update {
                it.copy(isSyncing = false, statusMessage = err.message ?: "Erro de sincronização LAN.")
            }
        }
    }

    suspend fun syncAllPeers() {
        val peers = lanPeerDao.getPeers()
        for (peer in peers) {
            syncWithDeviceId(peer.deviceId)
        }
    }

    private suspend fun startInternal() {
        if (server?.isRunning == true) return
        val deviceId = preferences.getOrCreateDeviceId()
        val name = deviceDisplayName()

        val srv = LanSyncServer(
            deviceId = deviceId,
            deviceName = name,
            json = json,
            validatePairingPin = { candidate ->
                val st = _runtimeState.value
                val valid = !st.activePairingPin.isNullOrBlank() &&
                    System.currentTimeMillis() <= st.pairingPinExpiresAtMs &&
                    st.activePairingPin == candidate.trim()
                if (valid) {
                    _runtimeState.update { it.copy(activePairingPin = null, pairingPinExpiresAtMs = 0L) }
                }
                valid
            },
            onPeerPaired = { peerId, peerName, secret, remoteHost ->
                val discovered = discoveredPeers.value.firstOrNull { it.deviceId == peerId }
                lanPeerDao.upsertPeer(
                    LanPairedPeerEntity(
                        deviceId = peerId,
                        deviceName = peerName,
                        sharedSecretEncrypted = cipher.encrypt(secret),
                        lastHost = discovered?.host ?: LanHostFormatter.sanitizeHost(remoteHost),
                        lastPort = discovered?.port ?: 0,
                        pairedAt = System.currentTimeMillis()
                    )
                )
                _runtimeState.update { it.copy(statusMessage = "$peerName pareado com sucesso!") }
            },
            getPeerSecret = { peerId ->
                lanPeerDao.getPeer(peerId)?.let { cipher.decrypt(it.sharedSecretEncrypted) }?.takeIf { it.isNotBlank() }
            },
            onExchangePayload = { incoming ->
                val res = lanSyncRepository.applyRemotePayload(incoming)
                lanPeerDao.getPeer(incoming.deviceId)?.let { existing ->
                    lanPeerDao.upsertPeer(existing.copy(lastSyncedMs = System.currentTimeMillis()))
                }
                _runtimeState.update {
                    it.copy(statusMessage = "Sync recebido de ${incoming.deviceName} (${res.totalChanges} alteração(ões)).")
                }
                lanSyncRepository.exportPayload(deviceId, name)
            }
        )
        val boundPort = runCatching { srv.start(0) }.getOrDefault(0)
        if (boundPort > 0) {
            server = srv
            nsdDiscovery.start(deviceId, name, boundPort)
            _runtimeState.update {
                it.copy(
                    isRunning = true,
                    listeningPort = boundPort,
                    statusMessage = "Ativo no Wi-Fi local (porta $boundPort)."
                )
            }
        }
    }

    private fun stopInternal() {
        nsdDiscovery.stop()
        server?.stop()
        server = null
        _runtimeState.update {
            LanSyncRuntimeState(isRunning = false, statusMessage = "Sincronização LAN desativada.")
        }
    }
}
