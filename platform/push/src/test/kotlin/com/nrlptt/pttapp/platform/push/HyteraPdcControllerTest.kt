package com.nrlptt.pttapp.platform.push

import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.model.CompanionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HyteraPdcControllerTest {
    @Test fun ordinaryAndroidDeviceIsNotDetectedAsHyteraPdc() {
        assertFalse(
            HyteraPdcDetector.isHyteraPdcDevice(
                manufacturer = "Google",
                model = "Pixel 9",
                dreamHardware = "",
                hasTpCallService = false,
            ),
        )
        assertFalse(
            HyteraPdcDetector.isHyteraPdcDevice(
                manufacturer = "Hytera",
                model = "PDC680",
                dreamHardware = "dream_t4",
                hasTpCallService = false,
            ),
        )
    }

    @Test fun pdc680AndPdc690WithTpCallServiceAreDetected() {
        assertTrue(
            HyteraPdcDetector.isHyteraPdcDevice(
                manufacturer = "Hytera",
                model = "PDC680",
                dreamHardware = "dream_t4",
                hasTpCallService = true,
            ),
        )
        assertTrue(
            HyteraPdcDetector.isHyteraPdcDevice(
                manufacturer = "Hytera",
                model = "PDC690",
                dreamHardware = "dream_t4",
                hasTpCallService = true,
            ),
        )
    }

    @Test fun displayFormatterPrefixesModeAndFormatsSpeakerForTopLcd() {
        val rxSnapshot = CompanionSnapshot(
            network = CompanionNetwork.NRL,
            destination = "公共大厅",
            speaker = "BG4XXX-1",
            callsign = "BH4RPN-115",
            connection = CompanionConnection.CONNECTED,
            isReceiving = true,
        )
        assertEquals(HyteraPdcCallPhase.RX, HyteraPdcDisplayFormatter.phase(rxSnapshot))
        assertEquals("NRL 公共大厅", HyteraPdcDisplayFormatter.contactName(rxSnapshot))
        assertEquals("BG4XXX-1", HyteraPdcDisplayFormatter.speakerName(rxSnapshot))

        val dmrTxSnapshot = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TG46001",
            callsign = "BH4RPN",
            connection = CompanionConnection.CONNECTED,
            isTransmitting = true,
        )
        assertEquals(HyteraPdcCallPhase.TX, HyteraPdcDisplayFormatter.phase(dmrTxSnapshot))
        assertEquals("DMR TG46001", HyteraPdcDisplayFormatter.contactName(dmrTxSnapshot))
        assertEquals("BH4RPN", HyteraPdcDisplayFormatter.speakerName(dmrTxSnapshot))

        val fmoIdleSnapshot = CompanionSnapshot(
            network = CompanionNetwork.FMO,
            destination = "FMO 洛凯集群测试非常长的名称需要截断保护点阵屏显示",
            connection = CompanionConnection.CONNECTED,
        )
        assertEquals(HyteraPdcCallPhase.IDLE, HyteraPdcDisplayFormatter.phase(fmoIdleSnapshot))
        assertTrue(HyteraPdcDisplayFormatter.contactName(fmoIdleSnapshot).startsWith("FMO "))
        assertTrue(HyteraPdcDisplayFormatter.contactName(fmoIdleSnapshot).length <= 24)
        assertEquals("", HyteraPdcDisplayFormatter.speakerName(fmoIdleSnapshot))

        val dmrRxDifferentTg = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TS1 TG91",
            speaker = "BG4XXX (4601234)",
            connection = CompanionConnection.CONNECTED,
            isReceiving = true,
        )
        assertEquals("DMR TS1 TG91", HyteraPdcDisplayFormatter.contactName(dmrRxDifferentTg))
        assertEquals("BG4XXX (4601234)", HyteraPdcDisplayFormatter.speakerName(dmrRxDifferentTg))

        val dmrDualSlotRx = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TS1 TG4601/TS2 TG91",
            speaker = "TS1 A · TS2 B",
            connection = CompanionConnection.CONNECTED,
            isReceiving = true,
        )
        assertEquals("DMR TS1 TG4601/TS2 TG91", HyteraPdcDisplayFormatter.contactName(dmrDualSlotRx))
        assertTrue(HyteraPdcDisplayFormatter.contactName(dmrDualSlotRx).length <= 24)
    }

    @Test fun pttInterceptedStatusRequiresBoundRegisteredAndZeroNbRssi() {
        assertFalse(HyteraPdcStatus(supported = true, serviceBound = true, registered = true, nbRssi = 5).pttInterceptedByThirdParty)
        assertFalse(HyteraPdcStatus(supported = true, serviceBound = true, registered = false, nbRssi = 0).pttInterceptedByThirdParty)
        assertTrue(HyteraPdcStatus(supported = true, serviceBound = true, registered = true, nbRssi = 0).pttInterceptedByThirdParty)
    }

    @Test fun snapshotPolicyRejectsStaleDiskSnapshotOverwrite() {
        val freshRx = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TS1 TG91",
            speaker = "BG4XXX",
            isReceiving = true,
            updatedAt = 2_000L,
        )
        val staleIdle = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TG46001",
            isReceiving = false,
            updatedAt = 1_950L,
        )
        val newerIdle = staleIdle.copy(updatedAt = 2_050L)

        assertFalse(HyteraPdcSnapshotPolicy.shouldAccept(incoming = staleIdle, current = freshRx))
        assertTrue(HyteraPdcSnapshotPolicy.shouldAccept(incoming = freshRx, current = freshRx))
        assertTrue(HyteraPdcSnapshotPolicy.shouldAccept(incoming = newerIdle, current = freshRx))
        assertTrue(HyteraPdcSnapshotPolicy.shouldAccept(incoming = staleIdle.copy(updatedAt = 0L), current = freshRx))
    }

    @Test fun serviceStartOnlyResumesHyteraWhenSnapshotIsConnectedOrConnecting() {
        assertTrue(HyteraPdcSnapshotPolicy.shouldResumeOnServiceStart(CompanionSnapshot(connection = CompanionConnection.CONNECTED)))
        assertTrue(HyteraPdcSnapshotPolicy.shouldResumeOnServiceStart(CompanionSnapshot(connection = CompanionConnection.CONNECTING)))
        assertFalse(HyteraPdcSnapshotPolicy.shouldResumeOnServiceStart(CompanionSnapshot(connection = CompanionConnection.DISCONNECTED)))
        assertFalse(HyteraPdcSnapshotPolicy.shouldResumeOnServiceStart(CompanionSnapshot(connection = CompanionConnection.ERROR)))
    }

    @Test fun channelKnobDecoderMapsNextToPlusOneAndPreviousToMinusOne() {
        assertEquals(1, HyteraChannelKnobDecoder.stepFor(1))
        assertEquals(1, HyteraChannelKnobDecoder.stepFor(2))
        assertEquals(-1, HyteraChannelKnobDecoder.stepFor(0))
    }

    @Test fun displayFormatterSupportsCompactCodeOnlyNameFirstAndMultilineStyles() {
        val dmrStandby = CompanionSnapshot(
            network = CompanionNetwork.DMR,
            destination = "TS2 全国中文（TG46001）",
            channelCode = "TS2 TG46001",
            channelName = "全国中文",
            connection = CompanionConnection.CONNECTED,
        )
        assertEquals("DMR TS2 46001 全国中文", HyteraPdcDisplayFormatter.contactName(dmrStandby, HyteraPdcDisplayStyle.COMPACT))
        assertEquals("DMR TS2 TG46001", HyteraPdcDisplayFormatter.contactName(dmrStandby, HyteraPdcDisplayStyle.CODE_ONLY))
        assertEquals("TS2 全国中文", HyteraPdcDisplayFormatter.contactName(dmrStandby, HyteraPdcDisplayStyle.NAME_FIRST))
        assertEquals("DMR\nTS2 TG46001\n全国中文", HyteraPdcDisplayFormatter.contactName(dmrStandby, HyteraPdcDisplayStyle.MULTILINE))

        val nrlStandby = CompanionSnapshot(
            network = CompanionNetwork.NRL,
            destination = "公共大厅",
            channelCode = "#0",
            channelName = "公共大厅",
            connection = CompanionConnection.CONNECTED,
        )
        assertEquals("NRL 公共大厅", HyteraPdcDisplayFormatter.contactName(nrlStandby, HyteraPdcDisplayStyle.COMPACT))
        assertEquals("NRL #0 公共大厅", HyteraPdcDisplayFormatter.contactName(nrlStandby, HyteraPdcDisplayStyle.CODE_ONLY))
        assertEquals("公共大厅", HyteraPdcDisplayFormatter.contactName(nrlStandby, HyteraPdcDisplayStyle.NAME_FIRST))
        assertEquals("NRL\n#0\n公共大厅", HyteraPdcDisplayFormatter.contactName(nrlStandby, HyteraPdcDisplayStyle.MULTILINE))

        val fmoStandby = CompanionSnapshot(
            network = CompanionNetwork.FMO,
            destination = "洛凯网络集群",
            channelCode = "BH6BPE-5",
            channelName = "洛凯网络集群",
            connection = CompanionConnection.CONNECTED,
        )
        assertEquals("FMO 洛凯网络集群", HyteraPdcDisplayFormatter.contactName(fmoStandby, HyteraPdcDisplayStyle.COMPACT))
        assertEquals("FMO BH6BPE-5", HyteraPdcDisplayFormatter.contactName(fmoStandby, HyteraPdcDisplayStyle.CODE_ONLY))
        assertEquals("洛凯网络集群", HyteraPdcDisplayFormatter.contactName(fmoStandby, HyteraPdcDisplayStyle.NAME_FIRST))
        assertEquals("FMO\n洛凯网络集群\nBH6BPE-5", HyteraPdcDisplayFormatter.contactName(fmoStandby, HyteraPdcDisplayStyle.MULTILINE))
    }
}
