package com.nrlptt.pttapp.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AprsParserTest {
    private val realCertificate = "imNGTU8EaHVzZXJDZXJ0GQPpZkJENkpEVRkCaFggIFRhZW0zYdC3wOanssyDfaxSdSYTX_V_tARfaz1zKN4aajEeqBpsElIoWED2Z-y8Lfwu8M0LaDtr9xR55ODnyZ5jtBnwyG4IAXdbCTH4NkOXvYlvOUTr8ANQte1t4ApL247Ducx2b1HBPRMK"
    @Test fun coordinateReferenceVectorsAndInvalidInputs() {
        assertEquals(39.88, AprsParser.coordinate("3952.80N")!!, 1e-7)
        assertEquals(119 + 31.57 / 60, AprsParser.coordinate("11931.57E")!!, 1e-7)
        assertEquals(-(29 + 46.37 / 60), AprsParser.coordinate("2946.37S")!!, 1e-7)
        assertEquals(-74.01, AprsParser.coordinate("07400.60W")!!, 1e-7)
        listOf("", "3952.80", "3952.80X", "3961.00N", "11960.00E", "ab52.80N").forEach { assertNull(it, AprsParser.coordinate(it)) }
    }
    @Test fun referenceStationParsesPositionCertificateAndFields() {
        val packet = parse("BG9JYT>APFMO4,TCPIP*,qAC,T2FMO:=3952.80NF11931.57EiFMO-V4,STATION,CERT:$realCertificate,CN,测试服务器,fmo.srv.ink,P1883,F500KM,U12/100,S1001,SIG:abc")
        assertEquals(AprsMessageKind.BROADCAST, packet.kind)
        assertEquals(AprsSubtype.STATION, packet.subtype)
        assertEquals(39.88, packet.latitude!!, 1e-7)
        assertEquals(616uL, packet.uid)
        assertEquals("CN", packet.country)
        assertEquals("测试服务器", packet.name)
        assertEquals("fmo.srv.ink", packet.host)
        assertEquals(1883, packet.port)
        assertEquals(500, packet.coverageKm)
        assertEquals(12, packet.online)
        assertEquals(100, packet.total)
        assertEquals(1001, packet.serverCode)
        assertEquals("abc", packet.signature)
    }
    @Test fun invalidCaAndSignatureDoNotBlockReceptionAndShOverridesHost() {
        val packet = parse("BG9JYT>APFMO4:=3952.80N/11931.57EiFMO-V4,STATION,CERT:$realCertificate,CN,Relay,old.example,SH:new.example,P64001,U3/9,F100KM,SIG:bad")
        assertFalse(packet.certificate!!.verifyCa())
        assertEquals("bad", packet.signature)
        assertEquals("new.example", packet.host)
        assertEquals(64001, packet.port)
        assertEquals(3, packet.online)
        assertEquals(100, packet.coverageKm)
    }
    @Test fun allV4SubtypesAndServerCodeParse() {
        AprsSubtype.entries.filter { it != AprsSubtype.OMCQ }.forEach { subtype ->
            val packet = parse("BG9JYT-7>APFMO4:=3952.80N/11931.57EiFMO-V4,${subtype.name},S2533")
            assertEquals(subtype, packet.subtype)
            assertEquals(2533, packet.serverCode)
        }
    }
    @Test fun legacyStationAndClientPacketsParse() {
        val station = parse("BI1FRI>APFMO:=3952.80N/11931.57EiFMO-STATION,OMCQ,SH:legacy.example,P1883,FREQ:433.2000,HEIGHT:72,RIG:TK-308,ANT:QTH")
        assertEquals(AprsSubtype.OMCQ, station.subtype)
        assertEquals(AprsDeviceKind.FMO_SERVER, station.deviceKind)
        assertEquals("legacy.example", station.host)
        assertEquals(433.2, station.frequencyMHz!!, 0.0)
        assertEquals(72, station.height)
        val client = parse("BI1SQH-15>APFMO:=3953.80N/11633.56EiFMO-CLIENT,BEACON,FREQ:434.0000")
        assertEquals(AprsDeviceKind.FMO_CLIENT, client.deviceKind)
        assertEquals(434.0, client.frequencyMHz!!, 0.0)
        assertNull(client.host)
    }
    @Test fun beaconParsesGb18030RadioFields() {
        val bytes = "BI1SQH-15>APFMO4:=3953.80NF11633.56EiFMO-V4,BEACON,FREQ:433.2000,HEIGHT:72,RIG:".toByteArray() +
            byteArrayOf(0xd7.toByte(), 0xcd.toByte(), 0xb2.toByte(), 0xa9.toByte()) + ",ANT:".toByteArray() +
            byteArrayOf(0xb1.toByte(), 0xb1.toByte(), 0xbe.toByte(), 0xa9.toByte())
        val packet = AprsParser.parse(bytes)!!
        assertEquals("淄博", packet.rig)
        assertEquals("北京", packet.antenna)
    }
    @Test fun clientBeaconStatusNrlAndOrdinaryAprsClassify() {
        val beacon = parse("BD4XGT>APFMO2,TCPIP*:=2946.37N10631.18E#.FMO 796 QTH")
        assertEquals(796uL, beacon.uid)
        assertEquals("2946.37N", beacon.latitudeText)
        val status = parse("BG9JYT>APFMO1,TCPIP*:>online")
        assertEquals(AprsMessageKind.STATUS, status.kind)
        val nrl = parse("BA4RN-10>NRLSRV,TCPIP*,qAS,BA4RN:!3201.86N/11830.36EI @udp://js.nrlptt.com:60050,NRL云互联服务器")
        assertEquals(AprsNetwork.NRL, nrl.network)
        assertEquals(AprsDeviceKind.NRL_SERVER, nrl.deviceKind)
        assertEquals("@udp://js.nrlptt.com:60050,NRL云互联服务器", nrl.comment)
        val ordinary = parse("N0CALL>APRS:=3952.80N/11931.57E-ordinary APRS")
        assertEquals(AprsNetwork.APRS, ordinary.network)
        assertEquals(AprsDeviceKind.APRS_STATION, ordinary.deviceKind)
        assertEquals("ordinary APRS", ordinary.comment)
    }
    @Test fun nrlDestinationVariantsAndUnrelatedLines() {
        listOf("NRLBOX" to AprsDeviceKind.NRL_BOX, "NRLAPP" to AprsDeviceKind.NRL_APP, "NRLMP" to AprsDeviceKind.NRL_MINI_PROGRAM, "NRLIOS" to AprsDeviceKind.NRL_IOS, "NRLNODE" to AprsDeviceKind.NRL_DEVICE).forEach { (destination, kind) ->
            assertEquals(kind, parse("N0CALL>$destination:=3952.80N/11931.57E-x").deviceKind)
        }
        assertNull(AprsParser.parse("# javAPRSSrv 4.3".toByteArray()))
        assertNull(AprsParser.parse("N0CALL>APRS::BG4QG    :hello".toByteArray()))
        assertNull(AprsParser.parse("malformed".toByteArray()))
    }
    @Test fun lineDecoderHandlesFragmentationCoalescingAndOverlongRecovery() {
        val input = "one\r\ntwo\nthree\r\n".toByteArray()
        val decoder = AprsLineDecoder()
        val lines = mutableListOf<ByteArray>()
        input.forEach { lines += decoder.append(byteArrayOf(it)) }
        assertEquals(listOf("one", "two", "three"), lines.map(::String))
        assertEquals(listOf("a", "b"), AprsLineDecoder().append("a\nb\r\n".toByteArray()).map(::String))
        val limited = AprsLineDecoder(16)
        assertTrue(runCatching { limited.append(ByteArray(17)) }.isFailure)
        assertEquals("ok", String(limited.append("ok\n".toByteArray()).single()))
    }
    private fun parse(line: String) = AprsParser.parse(line.toByteArray())!!
}
