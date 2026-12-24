package com.sintonia.iptv.sync.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

object LanHostFormatter {
    fun sanitizeHost(rawHost: String): String {
        val trimmed = rawHost.trim().removePrefix("[").removeSuffix("]")
        val withoutZone = trimmed.substringBefore('%')
        return withoutZone
    }

    fun buildHttpUrl(rawHost: String, port: Int, path: String): String {
        val clean = sanitizeHost(rawHost)
        val authorityHost = if (clean.contains(':')) "[$clean]" else clean
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        return "http://$authorityHost:$port$normalizedPath"
    }
}

data class DiscoveredLanPeer(
    val serviceName: String,
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int
)

@Singleton
class LanNsdDiscovery @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredLanPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredLanPeer>> = _discoveredPeers.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var localServiceName: String = ""
    private var localDeviceId: String = ""
    private val pendingResolves = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val isResolving = AtomicBoolean(false)

    fun start(deviceId: String, deviceName: String, port: Int) {
        stop()
        val mgr = nsdManager ?: return
        localDeviceId = deviceId
        val shortId = deviceId.take(6)
        localServiceName = "Sintonia-$shortId"

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = localServiceName
            serviceType = LanSyncConstants.SERVICE_TYPE
            setPort(port)
            setAttribute("deviceId", deviceId)
            setAttribute("name", deviceName.take(32))
            setAttribute("v", LanSyncConstants.PROTOCOL_VERSION.toString())
        }

        val regListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                localServiceName = info.serviceName
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(arg0: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = regListener
        runCatching { mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener) }

        val discListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceName == localServiceName) return
                enqueueResolve(mgr, service)
            }
            override fun onServiceLost(service: NsdServiceInfo) {
                _discoveredPeers.update { list -> list.filterNot { it.serviceName == service.serviceName } }
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { mgr.stopServiceDiscovery(this) }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = discListener
        runCatching { mgr.discoverServices(LanSyncConstants.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener) }
    }

    private fun enqueueResolve(mgr: NsdManager, service: NsdServiceInfo) {
        pendingResolves.add(service)
        drainResolveQueue(mgr)
    }

    @Suppress("DEPRECATION")
    private fun drainResolveQueue(mgr: NsdManager) {
        if (!isResolving.compareAndSet(false, true)) return
        val next = pendingResolves.poll()
        if (next == null) {
            isResolving.set(false)
            return
        }
        val started = runCatching {
            mgr.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    isResolving.set(false)
                    drainResolveQueue(mgr)
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    runCatching {
                        val rawHost = resolved.host?.hostAddress ?: return@runCatching
                        val host = LanHostFormatter.sanitizeHost(rawHost)
                        val port = resolved.port
                        if (host.isBlank() || port <= 0) return@runCatching
                        val attrs = resolved.attributes
                        val peerId = attrs["deviceId"]?.toString(Charsets.UTF_8).orEmpty()
                            .ifBlank { resolved.serviceName }
                        if (peerId == localDeviceId) return@runCatching
                        val peerName = attrs["name"]?.toString(Charsets.UTF_8).orEmpty()
                            .ifBlank { resolved.serviceName }
                        val peer = DiscoveredLanPeer(
                            serviceName = resolved.serviceName,
                            deviceId = peerId,
                            deviceName = peerName,
                            host = host,
                            port = port
                        )
                        _discoveredPeers.update { current ->
                            // Prefer IPv4 over IPv6 if the same deviceId is already discovered on IPv4
                            val existing = current.firstOrNull { it.deviceId == peer.deviceId }
                            val chosen = if (existing != null && !existing.host.contains(':') && peer.host.contains(':')) {
                                existing.copy(port = peer.port, deviceName = peer.deviceName)
                            } else {
                                peer
                            }
                            current.filterNot { it.deviceId == peer.deviceId } + chosen
                        }
                    }
                    isResolving.set(false)
                    drainResolveQueue(mgr)
                }
            })
        }.isSuccess
        if (!started) {
            isResolving.set(false)
            drainResolveQueue(mgr)
        }
    }

    fun stop() {
        val mgr = nsdManager
        pendingResolves.clear()
        isResolving.set(false)
        registrationListener?.let { listener ->
            runCatching { mgr?.unregisterService(listener) }
        }
        discoveryListener?.let { listener ->
            runCatching { mgr?.stopServiceDiscovery(listener) }
        }
        registrationListener = null
        discoveryListener = null
        _discoveredPeers.value = emptyList()
    }
}
