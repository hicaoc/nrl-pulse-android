package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HomebrewProtocolTest {
    @Test
    fun essidAddsExtensionAsTwoDecimalDigits() {
        assertEquals(4609999L, HomebrewProtocol.essid(4609999, 0))
        assertEquals(460999900L, HomebrewProtocol.essid(4609999, 1))
        assertEquals(460999908L, HomebrewProtocol.essid(4609999, 9))
    }

    @Test
    fun loginAndConfigurationFramesMatchHomebrewLayout() {
        assertArrayEquals(byteArrayOf(0x52, 0x50, 0x54, 0x4c, 0, 0x46, 0x57, 0xcf.toByte()), HomebrewProtocol.rptl(4609999))

        val config = HomebrewProtocol.rptc(HomebrewConfiguration(essid = 4609999, callsign = "N0CALL"))
        assertEquals(302, config.size)
        assertEquals("RPTC", config.copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertEquals("N0CALL  ", config.copyOfRange(8, 16).toString(Charsets.US_ASCII))
    }

    @Test
    fun rptkHashesSaltAndPasswordWithSha256() {
        val packet = HomebrewProtocol.rptk(4609999, byteArrayOf(1, 2, 3, 4), "password")
        assertEquals(40, packet.size)
        assertEquals("RPTK", packet.copyOfRange(0, 4).toString(Charsets.US_ASCII))
    }
}
