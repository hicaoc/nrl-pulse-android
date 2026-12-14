package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.Nrl21Protocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class NrlSessionTest {
    @Test fun delayedPermissionCannotRestoreTransmittingAfterDisconnect() = runTest {
        val session = NrlSession()
        val permission = CompletableDeferred<Boolean>()
        session.connect("127.0.0.1", 60050, "N0CALL", 1)
        val request = async(start = CoroutineStart.UNDISPATCHED) { session.requestPtt { permission.await() } }
        session.disconnect()
        permission.complete(true)
        assertNull(request.await())
        assertFalse(session.state.value.isTransmitting)
        session.close()
    }

    @Test fun staleOwnerCannotStopOrWriteIntoNewGeneration() = runTest {
        val session = NrlSession()
        session.connect("127.0.0.1", 60050, "N0CALL", 1)
        val old = session.requestPtt { true }!!
        session.disconnect()
        session.connect("127.0.0.1", 60051, "N0CALL", 1)
        val current = session.requestPtt { true }!!
        assertFalse(session.stopPtt(old))
        assertFalse(session.sendOpusFrame(old, byteArrayOf(1)))
        assertTrue(session.state.value.isTransmitting)
        assertTrue(session.stopPtt(current))
        assertFalse(session.state.value.isTransmitting)
        session.close()
    }

    @Test fun receivedVoiceUpdatesSpeakerAndStatistics() = runTest {
        val receiver = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val session = NrlSession()
        try {
            session.connect("127.0.0.1", receiver.localPort, "N0CALL", 1)
            val packet = Nrl21Protocol.opus(byteArrayOf(1, 2), 7, "OTHER", 9)
            receiver.send(DatagramPacket(packet, packet.size, InetAddress.getLoopbackAddress(), session.localPort))
            awaitCondition { session.state.value.activeSpeaker == "OTHER-9" }
            assertEquals(NrlConnectionState.CONNECTED, session.state.value.connection)
            assertEquals(1, session.state.value.stats.receivedPackets)
            assertTrue(session.state.value.stats.receivedBytes > 0)
        } finally {
            session.close()
            receiver.close()
        }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 4000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(condition())
    }
}
