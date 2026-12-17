package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomebrewProtocolTest {
    @Test fun fixedLoginKeyPingOptionsAndCloseVectorsMatchReference() {
        assertHex("5250544c01020304", HomebrewProtocol.rptl(0x01020304))
        assertHex("5250544b010203041997b5f6ba7ebe3775b0f09c0c3623f2b6ac0f5ff95926770a0e2922437c36e7", HomebrewProtocol.rptk(0x01020304, hex("01020304"), "password"))
        assertHex("52505450494e4701020304", HomebrewProtocol.rptPing(0x01020304))
        assertHex("525054434c01020304", HomebrewProtocol.rptClose(0x01020304))
        assertArrayEquals("RPTO".toByteArray() + hex("01020304") + "TS2=2601".toByteArray(), HomebrewProtocol.rptOptions(0x01020304, "TS2=2601"))
    }

    @Test fun configurationHasExactSizeOffsetsAndPadding() {
        val packet = HomebrewProtocol.rptc(configuration())
        assertEquals(302, packet.size)
        assertEquals("N0CALL  ", String(packet.copyOfRange(8, 16)))
        assertEquals("4460000004460000000101", String(packet.copyOfRange(16, 38)))
        assertEquals("0.00000000.000000000", String(packet.copyOfRange(38, 58)))
        assertEquals("Testville           ", String(packet.copyOfRange(58, 78)))
        assertEquals("Test description   ", String(packet.copyOfRange(78, 97)))
        val truncated = HomebrewProtocol.rptc(configuration().copy(callsign = "ABCDEFGHIJK", location = "L".repeat(30), description = "D".repeat(30)))
        assertEquals("ABCDEFGH", String(truncated.copyOfRange(8, 16)))
        assertEquals(20, truncated.copyOfRange(58, 78).count { it == 'L'.code.toByte() })
        assertEquals(19, truncated.copyOfRange(78, 97).count { it == 'D'.code.toByte() })
    }

    @Test fun defaultConfigurationUsesBrandMeisterCompliantFieldsAndNegativeCoordinates() {
        val packet = HomebrewProtocol.rptc(
            HomebrewConfiguration(essid = 4600552, callsign = "BH4RPN", latitude = -12.3456, longitude = -123.4567),
        )
        assertEquals(302, packet.size)
        assertEquals("433800000438800000", String(packet.copyOfRange(16, 34)))
        assertEquals("-12.3456-123.4567", String(packet.copyOfRange(38, 55)))
        assertEquals("3", String(packet.copyOfRange(97, 98)))
        assertEquals("www.qrz.com", String(packet.copyOfRange(98, 222)).trim())
        assertEquals("20250101_Pi-Star", String(packet.copyOfRange(222, 262)).trim())
        assertEquals("MMDVM_MMDVM_HS_Dual_Hat", String(packet.copyOfRange(262, 302)).trim())
    }

    @Test fun essidMappingAndOverflowMatchReference() {
        assertEquals(3201234, HomebrewProtocol.essid(3201234, 0))
        assertEquals(320123400, HomebrewProtocol.essid(3201234, 1))
        assertEquals(320123401, HomebrewProtocol.essid(3201234, 2))
        assertEquals(320123499, HomebrewProtocol.essid(3201234, 100))
        assertTrue(runCatching { HomebrewProtocol.essid(0xffffffffL, 1) }.isFailure)
    }

    @Test fun incomingPacketsAreParsedAndMalformedPacketsRejected() {
        assertEquals(HomebrewPacket.Acknowledgement(hex("01020304")), HomebrewProtocol.parse(hex("52505441434b01020304")))
        assertEquals(HomebrewPacket.Acknowledgement(ByteArray(0)), HomebrewProtocol.parse("RPTACK".toByteArray()))
        assertEquals(HomebrewPacket.Pong, HomebrewProtocol.parse("MSTPONG".toByteArray() + hex("01020304")))
        assertEquals(HomebrewPacket.NegativeAcknowledgement, HomebrewProtocol.parse("MSTNAK".toByteArray() + hex("01020304")))
        assertEquals(HomebrewPacket.MasterClosed, HomebrewProtocol.parse("MSTCL".toByteArray() + hex("01020304")))
        val voice = "DMRD".toByteArray() + ByteArray(51) { 0x5a }
        assertEquals(HomebrewPacket.Dmrd(voice), HomebrewProtocol.parse(voice))
        val legacyVoice = "DMRD".toByteArray() + ByteArray(49) { 0x5a }
        assertEquals(HomebrewPacket.Dmrd(legacyVoice + byteArrayOf(0, 0)), HomebrewProtocol.parse(legacyVoice))
        val malformed = listOf(ByteArray(0), "RPTAC".toByteArray(), "MSTPONG".toByteArray() + hex("010203"), "MSTPONG".toByteArray() + hex("0102030405"), "MSTNAK".toByteArray(), "MSTNAK".toByteArray() + hex("0102030405"), "MSTCL".toByteArray(), "MSTCL".toByteArray() + hex("0102030405"), "DMRD".toByteArray(), "DMRD".toByteArray() + ByteArray(50), "DMRD".toByteArray() + ByteArray(52), "UNKNOWN".toByteArray())
        malformed.forEach { assertTrue("Accepted malformed ${it.size}", runCatching { HomebrewProtocol.parse(it) }.isFailure) }
        assertTrue(runCatching { HomebrewProtocol.rptk(1, byteArrayOf(1, 2, 3), "x") }.isFailure)
        assertTrue(runCatching { HomebrewProtocol.rptOptions(1, "x".repeat(65500)) }.isFailure)
    }

    private fun configuration() = HomebrewConfiguration(
        essid = 123456789, callsign = "N0CALL", rxFrequency = 446000000, txFrequency = 446000000,
        txPower = 1, colorCode = 1, location = "Testville", description = "Test description",
        slots = "4", url = "https://example.test", softwareId = "PTTApp", packageId = "PTTInfra",
    )

    private fun assertHex(expected: String, actual: ByteArray) = assertArrayEquals(hex(expected), actual)
    private fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
