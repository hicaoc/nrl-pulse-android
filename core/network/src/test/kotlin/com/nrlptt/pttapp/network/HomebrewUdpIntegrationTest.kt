package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.protocol.HomebrewConfiguration
import com.nrlptt.pttapp.protocol.HomebrewProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HomebrewUdpIntegrationTest {
    @Test fun realUdpPerformsHandshakePingReconnectAndSecondHandshake() {
        val master = DatagramSocket(0, InetAddress.getLoopbackAddress()).apply { soTimeout = 3000 }
        val configuration = HomebrewServerConfiguration(
            host = "127.0.0.1",
            port = master.localPort,
            essid = 123456789,
            password = "password",
            callsign = "N0CALL",
            options = "TS2=2601",
            protocol = HomebrewConfiguration(
                essid = 123456789,
                callsign = "N0CALL",
                rxFrequency = 446000000,
                txFrequency = 446000000,
                location = "Testville",
                description = "UDP integration",
            ),
        )
        val captures = CopyOnWriteArrayList<ByteArray>()
        var masterFailure: Throwable? = null
        val worker = thread(name = "fake-homebrew-master") {
            try {
                repeat(2) { attempt ->
                    val salt = byteArrayOf(1, 2, 3, (4 + attempt).toByte())
                    val login = master.receive()
                    captures += login
                    assertEquals("RPTL", login.tag(4))
                    assertArrayEquals(HomebrewProtocol.rptl(configuration.essid), login)
                    master.reply("RPTACK".toByteArray() + salt)

                    val key = master.receive()
                    captures += key
                    assertEquals("RPTK", key.tag(4))
                    assertArrayEquals(HomebrewProtocol.rptk(configuration.essid, salt, configuration.password), key)
                    master.reply("RPTACK".toByteArray())

                    val repeaterConfiguration = master.receive()
                    captures += repeaterConfiguration
                    assertEquals("RPTC", repeaterConfiguration.tag(4))
                    assertEquals(302, repeaterConfiguration.size)
                    assertArrayEquals(HomebrewProtocol.rptc(configuration.protocol), repeaterConfiguration)
                    master.reply("RPTACK".toByteArray())

                    if (attempt == 0) {
                        val pending = mutableSetOf("RPTO", "RPTPING")
                        while (pending.isNotEmpty()) {
                            val packet = master.receive()
                            captures += packet
                            when {
                                packet.tag(4) == "RPTO" -> {
                                    assertArrayEquals(HomebrewProtocol.rptOptions(configuration.essid, configuration.options), packet)
                                    pending -= "RPTO"
                                }
                                packet.tag(7) == "RPTPING" -> {
                                    assertArrayEquals(HomebrewProtocol.rptPing(configuration.essid), packet)
                                    master.reply("MSTPONG".toByteArray() + packet.copyOfRange(7, 11))
                                    pending -= "RPTPING"
                                }
                                else -> fail("Unexpected packet during connected state: ${packet.tag(7)}")
                            }
                        }
                        master.reply("MSTCL".toByteArray() + configuration.essid.bytes())
                    } else {
                        while (true) {
                            val packet = master.receive()
                            captures += packet
                            if (packet.tag(5) == "RPTCL") {
                                assertArrayEquals(HomebrewProtocol.rptClose(configuration.essid), packet)
                                break
                            }
                            assertEquals("RPTO", packet.tag(4))
                        }
                    }
                }
            } catch (error: Throwable) {
                masterFailure = error
            }
        }

        val client = HomebrewClient(pingIntervalMs = 0, reconnectDelayMs = 20, handshakeTimeoutMs = 1000)
        try {
            client.connect(configuration)
            await { client.state.value == HomebrewConnectionState.CONNECTED }
            client.sendPing()
            await { captures.any { it.tag(7) == "RPTPING" } }
            await { captures.count { it.tag(4) == "RPTC" && it.size == 302 } == 2 && client.state.value == HomebrewConnectionState.CONNECTED }
            client.disconnect()
            worker.join(3000)
            assertTrue("Fake master did not finish", !worker.isAlive)
            masterFailure?.let { throw AssertionError("Fake master failed", it) }
            assertEquals(2, captures.count { it.tag(4) == "RPTL" })
            assertEquals(2, captures.count { it.tag(4) == "RPTK" })
            assertEquals(2, captures.count { it.tag(4) == "RPTC" && it.size == 302 })
            assertTrue(captures.any { it.tag(5) == "RPTCL" })
        } finally {
            client.close()
            master.close()
            worker.join(1000)
        }
    }

    private fun DatagramSocket.receive(): ByteArray {
        val buffer = ByteArray(65_507)
        val packet = DatagramPacket(buffer, buffer.size)
        receive(packet)
        lastPeer.address = packet.address
        lastPeer.port = packet.port
        return packet.data.copyOf(packet.length)
    }

    private fun DatagramSocket.reply(data: ByteArray) {
        send(DatagramPacket(data, data.size, lastPeer.address, lastPeer.port))
    }

    private fun Long.bytes() = byteArrayOf(
        (this shr 24).toByte(), (this shr 16).toByte(), (this shr 8).toByte(), toByte(),
    )

    private fun ByteArray.tag(count: Int) = String(this, 0, minOf(count, size), Charsets.US_ASCII)

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(condition())
    }

    companion object {
        private val lastPeer = object {
            var address: InetAddress = InetAddress.getLoopbackAddress()
            var port: Int = 0
        }
    }
}
