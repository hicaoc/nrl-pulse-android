package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.NrlPacketType
import com.nrlptt.pttapp.protocol.Nrl21Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class NrlUdpClientTest {
    @Test fun sendOpusProducesRealUdpTypeEightPacket() {
        val receiver = DatagramSocket(0, InetAddress.getLoopbackAddress()).apply { soTimeout = 3000 }
        val client = NrlUdpClient()
        try {
            client.connect("127.0.0.1", receiver.localPort, "N0CALL", 1)
            val payload = byteArrayOf(9, 8, 7, 6)
            client.sendOpus(payload)
            var decoded: com.nrlptt.pttapp.protocol.NrlPacket? = null
            while (decoded == null) {
                val packet = DatagramPacket(ByteArray(2048), 2048)
                receiver.receive(packet)
                val candidate = Nrl21Protocol.parse(packet.data.copyOf(packet.length))
                if (candidate?.type == NrlPacketType.OPUS) decoded = candidate
            }
            val opus = decoded!!
            assertEquals(NrlPacketType.OPUS, opus.type)
            assertArrayEquals(payload, opus.payload)
            awaitCondition { client.stats.sentPackets >= 2 }
            assertEquals(1, client.stats.sentOpusPackets)
        } finally {
            client.close()
            receiver.close()
        }
    }

    @Test fun validPacketsSetConnectedAndSixSecondTimeoutGoesOffline() {
        val receiver = DatagramSocket(0, InetAddress.getLoopbackAddress())
        var clock = 0L
        val client = NrlUdpClient(nowMs = { clock }, offlineCheckMs = 20)
        try {
            client.connect("127.0.0.1", receiver.localPort, "N0CALL", 1)
            val heartbeat = Nrl21Protocol.heartbeat("SERVER", 1)
            receiver.send(DatagramPacket(heartbeat, heartbeat.size, InetAddress.getLoopbackAddress(), client.localPort))
            awaitCondition { client.connected.value }
            assertEquals(1, client.stats.receivedPackets)
            assertEquals(heartbeat.size.toLong(), client.stats.receivedBytes)
            clock = 6001
            awaitCondition { !client.connected.value }
        } finally {
            client.close()
            receiver.close()
        }
    }

    @Test fun sendFailuresAreCountedAndDoNotMarkConnected() {
        val failing = object : DatagramSocket() {
            override fun send(packet: DatagramPacket) { throw java.net.SocketException("injected") }
            override fun receive(packet: DatagramPacket) { throw java.net.SocketTimeoutException() }
        }
        val client = NrlUdpClient(socketFactory = { failing })
        try {
            client.connect("127.0.0.1", 60050, "N0CALL", 1)
            awaitCondition { client.stats.sendFailures > 0 }
            assertEquals(false, client.connected.value)
        } finally { client.close() }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 4000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        org.junit.Assert.assertTrue(condition())
    }
}
