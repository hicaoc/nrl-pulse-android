package com.nrlptt.pttapp.location

import org.junit.Assert.assertEquals
import org.junit.Test

class AprsPacketTest {
    @Test
    fun formatsUncompressedPositionWithCallsignAndComment() {
        val packet = AprsPacket.position("BG4HAM-7", 32.0603, 118.7969, "NRL Android")

        assertEquals("BG4HAM-7>APNRL,TCPIP*:=3203.62N/11847.81E>NRL Android", packet)
    }

    @Test
    fun southernAndWesternCoordinatesUseCorrectHemispheres() {
        val packet = AprsPacket.position("N0CALL", -33.5, -70.25, "test")

        assertEquals("N0CALL>APNRL,TCPIP*:=3330.00S/07015.00W>test", packet)
    }
}
