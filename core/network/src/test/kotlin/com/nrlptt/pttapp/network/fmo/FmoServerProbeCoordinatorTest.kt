package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConfiguration
import com.nrlptt.pttapp.network.mqtt.MqttCredentials
import com.nrlptt.pttapp.network.mqtt.MqttTransport
import com.nrlptt.pttapp.network.mqtt.MqttTransportEvent
import com.nrlptt.pttapp.network.mqtt.MqttTransportFactory
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoServerProbeCoordinatorTest {
    private val coordinators = mutableListOf<FmoServerProbeCoordinator>()
    @After fun cleanup() { coordinators.forEach { it.close() } }
    @Test fun missingIdentityDoesNotCreateProbe() {
        val transports = ProbeFactory()
        val coordinator = coordinator(transports, identity = { error("missing") })
        coordinator.reconcile(listOf(server()))
        assertEquals(FmoProbeState.Unknown, coordinator.states.value[server().id])
        assertTrue(transports.transports.isEmpty())
    }
    @Test fun successfulConnackDisconnectsAndDeduplicates() {
        val transports = ProbeFactory()
        val coordinator = coordinator(transports)
        coordinator.reconcile(listOf(server()))
        await { transports.transports.size == 1 }
        succeed(transports, 0)
        await { coordinator.states.value[server().id] == FmoProbeState.Connectable }
        coordinator.reconcile(listOf(server()))
        coordinator.reconcile(listOf(server()))
        Thread.sleep(40)
        assertEquals(1, transports.transports.size)
        assertTrue(transports.transports.single().cancelled)
    }
    @Test fun lastSeenUpdatesDoNotReprobeButIdentityAndFingerprintChangesDo() {
        val transports = ProbeFactory()
        var identity = FmoIdentity("BD4XGT", 796u)
        val coordinator = coordinator(transports, identity = { identity })
        coordinator.reconcile(listOf(server()))
        await { transports.transports.size == 1 }; succeed(transports, 0)
        coordinator.reconcile(listOf(server(online = 99, lastSeen = 20)))
        Thread.sleep(30)
        assertEquals(1, transports.transports.size)
        identity = FmoIdentity("BG9JYT", 42u)
        coordinator.reconcile(listOf(server(online = 99)))
        await { transports.transports.size == 2 }; succeed(transports, 1)
        coordinator.reconcile(listOf(server(fingerprint = ByteArray(32) { 0x22 })))
        await { transports.transports.size == 3 }
    }
    @Test fun authenticationRefusalBecomesUntrustedAndSupportsRetry() {
        val transports = ProbeFactory()
        val coordinator = coordinator(transports)
        coordinator.reconcile(listOf(server()))
        repeat(3) { index ->
            await { transports.transports.size == index + 1 }
            val transport = transports.transports[index]
            transport.emit(MqttTransportEvent.Ready)
            await { transport.sent.isNotEmpty() }
            transport.receive(byteArrayOf(0x20, 3, 0, 0x87.toByte(), 0))
        }
        await { coordinator.states.value[server().id] is FmoProbeState.Untrusted }
        coordinator.reconcile(listOf(server()))
        Thread.sleep(30)
        assertEquals(3, transports.transports.size)
        coordinator.retry(server())
        await { transports.transports.size == 4 }
    }
    @Test fun queueRunsAtMostThreeProbesInParallel() {
        val transports = ProbeFactory()
        val coordinator = coordinator(transports)
        val servers = listOf("one", "two", "three", "four").map { server(host = "$it.example", callsign = it.uppercase()) }
        coordinator.reconcile(servers)
        await { transports.transports.size == 3 }
        Thread.sleep(40)
        assertEquals(3, transports.transports.size)
        assertEquals(FmoProbeState.Unknown, coordinator.states.value[servers[3].id])
        succeed(transports, 0)
        await { transports.transports.size == 4 }
        assertEquals(FmoProbeState.Probing, coordinator.states.value[servers[3].id])
    }
    @Test fun manualConnectionSuccessIsNotReprobed() {
        val transports = ProbeFactory()
        val coordinator = coordinator(transports)
        coordinator.markConnectable(server())
        coordinator.reconcile(listOf(server()))
        coordinator.reconcile(listOf(server(online = 100)))
        Thread.sleep(40)
        assertTrue(transports.transports.isEmpty())
        assertEquals(FmoProbeState.Connectable, coordinator.states.value[server().id])
    }
    private fun coordinator(transports: ProbeFactory, identity: () -> FmoIdentity = { FmoIdentity("BD4XGT", 796u) }) = FmoServerProbeCoordinator(
        identityProvider = identity,
        configurationFactory = { server, id -> MqttConfiguration(server.host, identity = id, serverCallsign = server.callsign, credentials = { MqttCredentials(id.callsign, "signed") }) },
        clientFactory = { MqttClient(transports, "PROBE", pingIntervalMs = 0) },
    ).also(coordinators::add)
    private fun succeed(transports: ProbeFactory, index: Int) {
        val transport = transports.transports[index]
        transport.emit(MqttTransportEvent.Ready)
        await { transport.sent.isNotEmpty() }
        transport.receive(byteArrayOf(0x20, 3, 0, 0, 0))
    }
    private fun server(host: String = "one.example", callsign: String = "ONE", online: Int = 1, lastSeen: Long = 10, fingerprint: ByteArray = ByteArray(32) { 0x11 }) =
        FmoDiscoveredServer(host, 1883, callsign, uid = 100u, fingerprint = fingerprint, online = online, lastSeen = lastSeen)
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
}
private class ProbeFactory : MqttTransportFactory {
    val transports = CopyOnWriteArrayList<ProbeTransport>()
    override fun create(host: String, port: Int, tls: Boolean): MqttTransport = ProbeTransport().also(transports::add)
}
private class ProbeTransport : MqttTransport {
    private var handler: ((MqttTransportEvent) -> Unit)? = null
    private val pending = mutableListOf<MqttTransportEvent>()
    val sent = CopyOnWriteArrayList<ByteArray>()
    @Volatile var cancelled = false
    @Synchronized override fun start(handler: (MqttTransportEvent) -> Unit) {
        this.handler = handler
        val queued = pending.toList()
        pending.clear()
        queued.forEach(handler)
    }
    override fun send(data: ByteArray): Boolean { sent += data; return true }
    override fun cancel() { cancelled = true }
    @Synchronized fun emit(event: MqttTransportEvent) {
        val current = handler
        if (current != null) current(event) else pending += event
    }
    fun receive(data: ByteArray) = emit(MqttTransportEvent.Received(data))
}
