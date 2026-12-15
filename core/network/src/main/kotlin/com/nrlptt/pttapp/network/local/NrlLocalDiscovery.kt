package com.nrlptt.pttapp.network.local

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class NrlLocalDiscovery(context: Context) : AutoCloseable {
    private val manager: NsdManager? = runCatching { context.getSystemService(NsdManager::class.java) }.getOrNull()
    private val multicast: WifiManager.MulticastLock? = runCatching {
        context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("nrl-local-discovery")
    }.getOrNull()
    private val devices = mutableMapOf<String, NrlLocalDevice>()
    private val mutableDevices = MutableStateFlow<List<NrlLocalDevice>>(emptyList())
    val discovered = mutableDevices.asStateFlow()
    private var running = false
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()

    @Synchronized fun start() {
        val nsd = manager ?: return
        if (running) return
        running = true
        runCatching {
            multicast?.setReferenceCounted(true)
            multicast?.acquire()
        }
        listOf("_nrl._tcp.", "_http._tcp.").forEach { type ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { runCatching { nsd.stopServiceDiscovery(this) } }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) { resolve(serviceInfo) }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) { remove(serviceInfo.serviceName) }
            }
            listeners += listener
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    private fun resolve(service: NsdServiceInfo) {
        val nsd = manager ?: return
        runCatching {
            nsd.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress ?: return
                    val metadata = serviceInfo.attributes.mapValues { (_, value) -> value?.toString(Charsets.UTF_8).orEmpty() }
                    val isNrlService = serviceInfo.serviceType.contains("nrl", ignoreCase = true)
                    val looksLikeNrlHttp = metadata.containsKey("call") || serviceInfo.serviceName.contains("NRL", ignoreCase = true)
                    if (!isNrlService && !looksLikeNrlHttp) return
                    val device = runCatching {
                        NrlLocalDevice(serviceInfo.serviceName, host, serviceInfo.port, metadata,
                            if (isNrlService) NrlLocalTransport.UDP else NrlLocalTransport.HTTP)
                    }.getOrNull() ?: return
                    synchronized(devices) { devices[device.serviceName] = device }
                    publish()
                }
            })
        }
    }

    private fun remove(serviceName: String) {
        synchronized(devices) { devices.remove(serviceName) }
        publish()
    }
    private fun publish() { mutableDevices.value = synchronized(devices) { devices.values.sortedBy(NrlLocalDevice::displayName) } }

    @Synchronized override fun close() {
        if (!running) return
        running = false
        listeners.forEach { runCatching { manager?.stopServiceDiscovery(it) } }
        listeners.clear()
        synchronized(devices) { devices.clear() }
        publish()
        runCatching { if (multicast?.isHeld == true) multicast.release() }
    }
}
