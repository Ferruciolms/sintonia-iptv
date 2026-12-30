package com.sintonia.iptv.sync.lan

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight embedded HTTP/1.1 JSON server for LAN P2P sync (zero extra APK dependencies).
 */
class LanSyncServer(
    private val deviceId: String,
    private val deviceName: String,
    private val json: Json,
    private val validatePairingPin: (String) -> Boolean,
    private val onPeerPaired: suspend (peerDeviceId: String, peerDeviceName: String, sharedSecret: String, remoteHost: String) -> Unit,
    private val getPeerSecret: suspend (peerDeviceId: String) -> String?,
    private val onExchangePayload: suspend (incoming: LanSyncPayload) -> LanSyncPayload
) {
    private var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val connectionSemaphore = Semaphore(MAX_CONCURRENT_CONNECTIONS)
    private val failedPairAttempts = AtomicInteger(0)
    private val pairLockoutUntilMs = AtomicLong(0L)

    val port: Int
        get() = serverSocket?.localPort ?: 0

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false

    fun start(preferredPort: Int = 0): Int {
        if (isRunning) return port
        if (!scope.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        val socket = ServerSocket(preferredPort).apply { reuseAddress = true }
        serverSocket = socket
        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                if (!connectionSemaphore.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                launch {
                    try {
                        runCatching { handleClient(client) }
                    } finally {
                        connectionSemaphore.release()
                    }
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope.cancel()
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 15_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val request = when (val readResult = runCatching { readHttpRequest(input) }.getOrNull()) {
                is ReadRequestResult.Ok -> readResult.request
                is ReadRequestResult.PayloadTooLarge -> {
                    runCatching {
                        writeJsonResponse(output, 413, "Payload Too Large", """{"error":"Payload excede o limite de 10 MB"}""")
                    }
                    return
                }
                null -> return
            }
            val remoteHost = LanHostFormatter.sanitizeHost(client.inetAddress?.hostAddress.orEmpty())

            runCatching {
                when {
                    request.method == "GET" && request.path == "/sync/ping" -> {
                        val body = json.encodeToString(LanPingResponse(deviceId, deviceName))
                        writeJsonResponse(output, 200, "OK", body)
                    }

                    request.method == "POST" && request.path == "/sync/pair" -> {
                        val nowMs = System.currentTimeMillis()
                        if (nowMs < pairLockoutUntilMs.get()) {
                            writeJsonResponse(output, 429, "Too Many Requests", """{"error":"Muitas tentativas. Aguarde para tentar novamente."}""")
                            return
                        }
                        val req = runCatching {
                            json.decodeFromString<LanPairRequest>(request.body.toString(Charsets.UTF_8))
                        }.getOrNull()
                        if (req == null || !validatePairingPin(req.pin)) {
                            if (failedPairAttempts.incrementAndGet() >= MAX_PAIR_ATTEMPTS) {
                                pairLockoutUntilMs.set(nowMs + PAIR_LOCKOUT_MS)
                                failedPairAttempts.set(0)
                            }
                            writeJsonResponse(output, 403, "Forbidden", """{"error":"PIN inválido ou expirado"}""")
                            return
                        }
                        failedPairAttempts.set(0)
                        pairLockoutUntilMs.set(0L)
                        val secret = LanHmacAuth.generateSharedSecret()
                        onPeerPaired(req.deviceId, req.deviceName, secret, remoteHost)
                        val resp = json.encodeToString(LanPairResponse(deviceId, deviceName, secret))
                        writeJsonResponse(output, 200, "OK", resp)
                    }

                    request.method == "POST" && request.path == "/sync/exchange" -> {
                        val peerId = request.headers[LanSyncConstants.HEADER_DEVICE_ID.lowercase()].orEmpty()
                        val sig = request.headers[LanSyncConstants.HEADER_SIGNATURE.lowercase()]
                        val secret = getPeerSecret(peerId)
                        if (secret == null || !LanHmacAuth.verify(request.body, secret, sig)) {
                            writeJsonResponse(output, 401, "Unauthorized", """{"error":"Assinatura inválida"}""")
                            return
                        }
                        val incoming = runCatching {
                            json.decodeFromString<LanSyncPayload>(request.body.toString(Charsets.UTF_8))
                        }.getOrNull()
                        if (incoming == null || incoming.deviceId != peerId) {
                            writeJsonResponse(output, 400, "Bad Request", """{"error":"Payload inválido"}""")
                            return
                        }
                        val outgoing = onExchangePayload(incoming)
                        val respBytes = json.encodeToString(outgoing).toByteArray(Charsets.UTF_8)
                        val respSig = LanHmacAuth.sign(respBytes, secret)
                        writeJsonResponse(
                            output = output,
                            status = 200,
                            reason = "OK",
                            bodyBytes = respBytes,
                            extraHeaders = mapOf(
                                LanSyncConstants.HEADER_DEVICE_ID to deviceId,
                                LanSyncConstants.HEADER_SIGNATURE to respSig
                            )
                        )
                    }

                    else -> {
                        writeJsonResponse(output, 404, "Not Found", """{"error":"Rota não encontrada"}""")
                    }
                }
            }.onFailure {
                runCatching {
                    writeJsonResponse(output, 500, "Internal Server Error", """{"error":"Erro interno na sincronização LAN"}""")
                }
            }
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private sealed interface ReadRequestResult {
        data class Ok(val request: HttpRequest) : ReadRequestResult
        data object PayloadTooLarge : ReadRequestResult
    }

    private fun readHttpRequest(input: BufferedInputStream): ReadRequestResult? {
        val headerBytes = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            if (headerBytes.size() > 64 * 1024) return null
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) 4 else 0
                else -> 0
            }
            if (state == 4) break
        }

        val headerLines = headerBytes.toString("UTF-8").split("\r\n").filter { it.isNotBlank() }
        val requestLine = headerLines.firstOrNull()?.split(" ") ?: return null
        if (requestLine.size < 2) return null
        val method = requestLine[0].uppercase()
        val path = requestLine[1].substringBefore('?')

        val headers = LinkedHashMap<String, String>()
        for (line in headerLines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }

        val contentLengthHeader = headers["content-length"]
        val contentLength = if (contentLengthHeader != null) {
            val parsed = contentLengthHeader.toLongOrNull() ?: return null
            if (parsed < 0L) return null
            if (parsed > MAX_BODY_BYTES.toLong()) return ReadRequestResult.PayloadTooLarge
            parsed.toInt()
        } else {
            0
        }
        val body = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val n = input.read(body, readTotal, contentLength - readTotal)
            if (n <= 0) break
            readTotal += n
        }
        val req = HttpRequest(method, path, headers, if (readTotal == contentLength) body else body.copyOf(readTotal))
        return ReadRequestResult.Ok(req)
    }

    private fun writeJsonResponse(
        output: OutputStream,
        status: Int,
        reason: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        writeJsonResponse(output, status, reason, body.toByteArray(Charsets.UTF_8), extraHeaders)
    }

    private fun writeJsonResponse(
        output: OutputStream,
        status: Int,
        reason: String,
        bodyBytes: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val sb = StringBuilder()
            .append("HTTP/1.1 $status $reason\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ${bodyBytes.size}\r\n")
            .append("Connection: close\r\n")
        extraHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.UTF_8))
        output.write(bodyBytes)
        output.flush()
    }

    companion object {
        private const val MAX_CONCURRENT_CONNECTIONS = 16
        private const val MAX_BODY_BYTES = 10 * 1024 * 1024
        private const val MAX_PAIR_ATTEMPTS = 5
        private const val PAIR_LOCKOUT_MS = 60_000L
    }
}
