package com.nrlptt.pttapp.network.fmo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConfiguration
import com.nrlptt.pttapp.network.mqtt.MqttConnectionState
import com.nrlptt.pttapp.network.mqtt.MqttCredentials
import com.nrlptt.pttapp.network.mqtt.MqttPacket
import com.nrlptt.pttapp.network.mqtt.MqttTransport
import com.nrlptt.pttapp.network.mqtt.MqttTransportEvent
import com.nrlptt.pttapp.network.mqtt.MqttTransportFactory
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FmoNativeVoiceLoopbackTest {
    @Test fun opusAndAdpcmTwoClientLoopback() {
        listOf(FmoVoiceMode.OPUS, FmoVoiceMode.ADPCM).forEach { mode ->
            val factory = LoopbackFactory()
            val txClient = MqttClient(factory, "TX01", pingIntervalMs = 0)
            val rxClient = MqttClient(factory, "RX01", pingIntervalMs = 0)
            val tx = FmoVoiceSession(txClient, FmoIdentity("BD4XGT", 796u))
            val rx = FmoVoiceSession(rxClient, FmoIdentity("BG9JYT", 447u))
            val received = CopyOnWriteArrayList<ShortArray>()
            rx.onPcm = { received += it }
            try {
                txClient.connect(config("BD4XGT"))
                rxClient.connect(config("BG9JYT"))
                await { factory.transports.size == 2 }
                factory.transports.forEach { transport ->
                    transport.emit(MqttTransportEvent.Ready)
                    await { transport.sent.isNotEmpty() }
                    transport.receive(byteArrayOf(0x20, 3, 0, 0, 0))
                }
                await { txClient.state.value == MqttConnectionState.Connected && rxClient.state.value == MqttConnectionState.Connected }
                factory.transports.forEach { sender ->
                    sender.onPublish = { payload -> factory.transports.filter { it !== sender }.forEach { it.receive(MqttPacket.publish("FMO/RAW", payload)) } }
                }
                tx.startPtt(mode)
                tx.feedPcm(ShortArray(1920) { ((it * 197) % 30001 - 15000).toShort() })
                tx.stopPtt()
                val expectedPackets = if (mode == FmoVoiceMode.OPUS) 6 else 3
                await { received.size == expectedPackets }
                val expectedSamples = if (mode == FmoVoiceMode.OPUS) 320 else 640
                assertTrue(received.all { it.size == expectedSamples })
                assertTrue(received.any { samples -> samples.any { it != 0.toShort() } })
                assertEquals(expectedPackets.toLong(), tx.statistics.value.attemptedTxPackets.toLong())
                assertEquals(expectedPackets.toLong(), rx.statistics.value.rxPackets.toLong())
            } finally {
                tx.close(); rx.close(); txClient.close(); rxClient.close()
            }
        }
    }
    private fun config(callsign: String) = MqttConfiguration("unit.test", identity = FmoIdentity(callsign, 796u), serverCallsign = "SERVER", credentials = { MqttCredentials(callsign, "signed") })
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }
    private class LoopbackFactory : MqttTransportFactory {
        val transports = CopyOnWriteArrayList<LoopbackTransport>()
        override fun create(host: String, port: Int, tls: Boolean): MqttTransport = LoopbackTransport().also(transports::add)
    }
    private class LoopbackTransport : MqttTransport {
        private var handler: ((MqttTransportEvent) -> Unit)? = null
        val sent = CopyOnWriteArrayList<ByteArray>()
        var onPublish: ((ByteArray) -> Unit)? = null
        override fun start(handler: (MqttTransportEvent) -> Unit) { this.handler = handler }
        override fun send(data: ByteArray): Boolean {
            sent += data.copyOf()
            runCatching { MqttPacket.incomingPublish(data) }.getOrNull()?.takeIf { it.first == "FMO/RAW" }?.let { onPublish?.invoke(it.second) }
            return true
        }
        override fun cancel() = Unit
        fun emit(event: MqttTransportEvent) { handler?.invoke(event) }
        fun receive(data: ByteArray) = emit(MqttTransportEvent.Received(data))
    }
}
