package com.nrlptt.pttapp.network

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nrlptt.pttapp.protocol.DmrDFrame
import com.nrlptt.pttapp.protocol.DmrFrameCodec
import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DmrNativeLoopbackTest {
    @Test fun realAmbeTxMatchesReferenceAndRxDecodesThreeFrames() {
        val factory = FakeFactory()
        val client = HomebrewClient(factory = factory, pingIntervalMs = 0)
        val session = DmrDirectSession(client = client, streamIdGenerator = { 0x01020304 })
        val decoded = CopyOnWriteArrayList<ShortArray>()
        session.onPcm = { decoded += it }
        try {
            val configuration = HomebrewServerConfiguration(
                "unit.test", 62031, 0x11223344, "password", "N0CALL",
                protocol = HomebrewConfiguration(0x11223344, "N0CALL"),
            )
            session.connect(configuration, 0x012345, 0x6789ab, 2, 9)
            await { factory.transports.size == 1 }
            val transport = factory.transports.single()
            transport.emit(HomebrewTransportEvent.Ready)
            await { transport.sent.size == 1 }
            transport.receive("RPTACK".toByteArray() + byteArrayOf(1, 2, 3, 4))
            await { transport.sent.size == 2 }
            transport.receive("RPTACK".toByteArray())
            await { transport.sent.size == 3 }
            transport.receive("RPTACK".toByteArray())
            await { client.state.value == HomebrewConnectionState.CONNECTED }

            assertTrue(session.startPtt())
            repeat(3) { frame -> session.appendPcm(referencePcm(frame)) }
            await { transport.sent.dmrd().size >= 2 }
            val burst = transport.sent.dmrd()[1]
            assertArrayEquals(
                hex("444d5244010123456789ab11223344900403020199caa0700550352a6ba8f8a27207f7d5dd57dfd754652a6bddc48253706559e3ef0000"),
                burst,
            )
            session.stopPtt()

            transport.receive(transport.sent.dmrd().first())
            transport.receive(burst)
            transport.receive(transport.sent.dmrd().last())
            await { decoded.size == 3 }
            assertTrue(decoded.all { it.size == 160 })
            assertTrue(decoded.any { samples -> samples.any { it != 0.toShort() } })
            assertEquals(0x012345, DmrDFrame.parse(burst).sourceId)
        } finally {
            session.close()
            client.close()
        }
    }

    private fun referencePcm(frame: Int) = ShortArray(160) { index ->
        val t = frame * 160 + index
        var value = ((t * 197 + (t % 17) * 613 + frame * 1237) % 30001) - 15000
        value += ((t % 29) - 14) * 173
        value.coerceIn(-32768, 32767).toShort()
    }

    private fun List<ByteArray>.dmrd() = filter { it.size >= 4 && String(it, 0, 4) == "DMRD" }
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }

    private fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private class FakeFactory : HomebrewTransportFactory {
        val transports = CopyOnWriteArrayList<FakeTransport>()
        override fun create(host: String, port: Int): HomebrewTransport = FakeTransport().also(transports::add)
    }

    private class FakeTransport : HomebrewTransport {
        private var handler: ((HomebrewTransportEvent) -> Unit)? = null
        val sent = CopyOnWriteArrayList<ByteArray>()
        override fun start(handler: (HomebrewTransportEvent) -> Unit) { this.handler = handler }
        override fun send(data: ByteArray): Boolean { sent += data.copyOf(); return true }
        override fun cancel() = Unit
        fun emit(event: HomebrewTransportEvent) { handler?.invoke(event) }
        fun receive(data: ByteArray) = emit(HomebrewTransportEvent.Received(data))
    }
}
