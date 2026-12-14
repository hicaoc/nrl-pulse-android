package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.protocol.FmoCborValue
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmoBeaconQsoTest {
    @Test fun signedBeaconMatchesPacketAndTbsFields() {
        val credentials = FakeCredentials()
        val config = FmoBeaconConfiguration(true, 600, "TK-308", 433.2, "QTH", 72, "hello", 39.88, 119 + 31.57 / 60)
        val packet = FmoBeaconPacketBuilder.makePacket(config, FmoIdentity("BG9JYT", 447u), 7, credentials, 1200)
        assertEquals("BG9JYT-7>APFMO4,TCPIP*:=3952.80NF11931.57EiFMO-V4,BEACON,CERT:Y2VydA,FREQ:433.2000,HEIGHT:72,RIG:TK-308,ANT:QTH,SIG:c2ln", packet)
        assertEquals("BG9JYT-7>APFMO2,TCPIP*:>hello", FmoBeaconPacketBuilder.makeStatusPacket(config, FmoIdentity("BG9JYT", 447u), 7))
        val fields = (FmoCborValue.decode(credentials.tbs.single()) as FmoCborValue.FmoArray).values
        assertEquals(13, fields.size)
        assertEquals(FmoCborValue.Text("3952.80N"), fields[5])
        assertEquals(FmoCborValue.Unsigned(72u), fields[9])
        assertTrue(runCatching { FmoBeaconPacketBuilder.makePacket(config.copy(frequencyMHz = 0.0), FmoIdentity("BG9JYT", 447u), 7, credentials, 1200) }.isFailure)
    }
    @Test fun maidenheadTopicOutgoingThenIncomingConfirm() {
        assertEquals("OM89ev", FmoQsoProtocol.maidenheadGrid(39.9, 116.4))
        assertEquals("FF26xd", FmoQsoProtocol.maidenheadGrid(-33.865, -74.006))
        assertEquals(2533uL, FmoQsoProtocol.targetUid("FMO/QSO/UID/2533"))
        assertNull(FmoQsoProtocol.targetUid("FMO/RAW"))
        val store = FmoQsoConfirmationStore { 1786318700 }
        val sent = store.makeOutgoingConfirmation("BG8LLD", 2533u, "BD4XGT", "OM89ev", "73 通联愉快", 438500000u, "测试台", "BG9JYT")
        assertEquals(FmoQsoStatus.PENDING_CONFIRMATION, sent.record.status)
        val wire = FmoQsoPayload.decode(sent.payload)!!
        assertEquals("BD4XGT", wire.fromCallsign)
        val reply = FmoQsoPayload(9u, 1786318790u, 438500000u, "BG8LLD", "OM92qj", "BD4XGT", "OM89ev", "73 收到！", "FMO", "测试台", "BG9JYT").encode()
        val received = store.ingestIncoming("FMO/QSO/UID/3187", reply, 3187u, "BD4XGT") { 2533u }!!
        assertEquals(FmoQsoStatus.CONFIRMED, received.status)
        assertNull(store.pendingIncoming)
        assertTrue(store.records.all { it.status == FmoQsoStatus.CONFIRMED })
    }
    @Test fun incomingPendingThenOutgoingConfirmsAndRejectsOtherInputs() {
        val store = FmoQsoConfirmationStore { 1786318900 }
        val payload = FmoQsoPayload(3u, 1786318800u, 0u, "BG8LLD", "OM92qj", "BD4XGT", "", "73", "FMO", "测试台", "BG9JYT").encode()
        assertNull(store.ingestIncoming("FMO/QSO/UID/9999", payload, 3187u, "BD4XGT") { 2533u })
        assertNull(store.ingestIncoming("FMO/QSO/UID/3187", "{\"callsign\":\"BG8LLD\"}".toByteArray(), 3187u, "BD4XGT") { 2533u })
        val incoming = store.ingestIncoming("FMO/QSO/UID/3187", payload, 3187u, "BD4XGT") { 2533u }!!
        assertEquals(FmoQsoStatus.RECEIVED_PENDING_REPLY, incoming.status)
        assertEquals("BG8LLD", store.pendingIncoming?.peer)
        val reply = store.makeOutgoingConfirmation(incoming.peer, incoming.peerUid, "BD4XGT", "OM89ev", "73", 0u, "测试台", "BG9JYT")
        assertEquals(FmoQsoStatus.CONFIRMED, reply.record.status)
        assertNull(store.pendingIncoming)
        assertTrue(runCatching { store.makeOutgoingConfirmation("BD4XGT-7", 1u, "BD4XGT", "", "", 0u, "", "") }.isFailure)
    }
}
private class FakeCredentials : FmoBeaconCredentialProvider {
    val tbs = mutableListOf<ByteArray>()
    override fun certificateBlob() = "cert".toByteArray()
    override fun sign(data: ByteArray): ByteArray { tbs += data; return "sig".toByteArray() }
}
