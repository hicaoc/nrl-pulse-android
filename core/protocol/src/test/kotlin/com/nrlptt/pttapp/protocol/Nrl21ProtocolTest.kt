package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class Nrl21ProtocolTest {
    @Before fun resetStats() = Nrl21Protocol.resetStats()
    @Test
    fun heartbeatUsesNrl2BigEndianHeader() {
        val packet = Nrl21Protocol.heartbeat("BG4HAM", 68, 32.0603, 118.7969)

        assertEquals(48, packet.size)
        assertArrayEquals(byteArrayOf(0x4e, 0x52, 0x4c, 0x32), packet.copyOfRange(0, 4))
        assertEquals(2, packet[20].toInt())
        assertEquals(68, packet[30].toInt())
        assertEquals(115, packet[31].toInt())

        val defaultPacket = Nrl21Protocol.heartbeat("BG4HAM")
        assertEquals(115, defaultPacket[30].toInt())
        assertEquals(115, defaultPacket[31].toInt())
    }

    @Test
    fun voiceRoundTripPreservesIdentityAndPayload() {
        val payload = ByteArray(160) { (it % 127).toByte() }
        val packet = Nrl21Protocol.voice(payload, 513, "N0CALL", 1)

        val decoded = Nrl21Protocol.parse(packet)

        assertEquals(NrlPacketType.VOICE, decoded?.type)
        assertEquals(513, decoded?.sequence)
        assertEquals("N0CALL", decoded?.callsign)
        assertEquals(1, decoded?.ssid)
        assertArrayEquals(payload, decoded?.payload)
    }

    @Test
    fun textUsesCompactUtf8Payload() {
        val packet = Nrl21Protocol.text("你好 NRL", "BG4QG", 1)
        val decoded = Nrl21Protocol.parse(packet)

        assertEquals(NrlPacketType.TEXT, decoded?.type)
        assertEquals("你好 NRL", decoded?.payload?.toString(Charsets.UTF_8))
    }

    @Test
    fun rejectsShortOrInvalidPackets() {
        assertNull(Nrl21Protocol.parse(ByteArray(47)))
        assertNull(Nrl21Protocol.parse(ByteArray(48)))
    }

    @Test fun parsesTypeNineIdentityIpAndFallback() {
        val data = Nrl21Protocol.heartbeat("SERVER", 200)
        data[20] = 9
        data[6] = 0x07; data[7] = 0x04; data[8] = 0xE1.toByte()
        "BG4QG".toByteArray().copyInto(data, 32)
        data[38] = 12
        byteArrayOf(192.toByte(), 168.toByte(), 1, 8).copyInto(data, 39)
        val packet = Nrl21Protocol.parse(data)!!
        assertEquals("BG4QG", packet.displayCallsign)
        assertEquals(12, packet.displaySsid)
        assertEquals("BG4QG-12", packet.displayString)
        assertEquals(0xC0A80108L, packet.originalIp)
        assertTrue(packet.isServerInterconnect)
        for (index in 32..38) data[index] = 0
        assertEquals("DMR:460001", Nrl21Protocol.parse(data)?.displayString)
    }

    @Test fun statisticsTrackLengthVersionAndShortPackets() {
        val compatible = Nrl21Protocol.heartbeat("N0CALL", 1)
        compatible[5] = 0
        assertNotNull(Nrl21Protocol.parse(compatible))
        assertNull(Nrl21Protocol.parse(ByteArray(47)))
        val invalid = Nrl21Protocol.heartbeat("N0CALL", 1)
        invalid[0] = 0
        assertNull(Nrl21Protocol.parse(invalid))
        assertEquals(3, Nrl21Protocol.stats.totalParsed)
        assertEquals(1, Nrl21Protocol.stats.invalidLength)
        assertEquals(1, Nrl21Protocol.stats.shortPackets)
        assertEquals(1, Nrl21Protocol.stats.invalidVersion)
    }

    @Test fun g711PacketsAlwaysUseFixed208ByteSilentPadding() {
        val packet = Nrl21Protocol.voice(byteArrayOf(1, 2), 1, "N0CALL", 1)
        assertEquals(208, packet.size)
        assertEquals(1, packet[48].toInt())
        assertEquals(2, packet[49].toInt())
        assertTrue(packet.copyOfRange(50, 208).all { it == 0x55.toByte() })
        assertEquals(208, Nrl21Protocol.voice(ByteArray(500), 1, "N0CALL", 1).size)
    }

    @Test fun comPacketUsesType12TotalLengthAndRawPayload() {
        val civ = byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0x5E, 0xE0.toByte(), 0x03, 0xFD.toByte())
        val packet = Nrl21Protocol.com(civ, 0x0102, "BG4QG", 115)

        assertEquals(48 + civ.size, packet.size)
        val declaredLen = ((packet[4].toInt() and 0xff) shl 8) or (packet[5].toInt() and 0xff)
        assertEquals(48 + civ.size, declaredLen)
        assertEquals(12, packet[20].toInt() and 0xff)

        val decoded = Nrl21Protocol.parse(packet)
        assertNotNull(decoded)
        assertEquals(NrlPacketType.COM, decoded?.type)
        assertEquals(0x0102, decoded?.sequence)
        assertEquals("BG4QG", decoded?.callsign)
        assertEquals(115, decoded?.ssid)
        assertArrayEquals(civ, decoded?.payload)
        assertEquals(0, Nrl21Protocol.stats.invalidLength)
    }
}
