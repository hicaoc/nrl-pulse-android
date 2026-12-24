package com.nrlptt.pttapp.platform.push

import com.nrlptt.pttapp.model.BluetoothPttProtocol
import com.nrlptt.pttapp.model.BluetoothPttTransport
import com.nrlptt.pttapp.model.PttBroadcastDecoder
import com.nrlptt.pttapp.model.PttKeyBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PttKeyBindingTest {
    @Test fun hyteraP60KeyCode634IsRecognized() {
        val binding = PttKeyBinding(keyCode = 634)
        assertTrue(binding.matchesKey(634))
        assertFalse(binding.matchesKey(636))
        assertEquals(634, PttKeyBinding.HYTERA_P60_KEY_CODE)
    }

    @Test fun broadcastLearningDerivesReleaseAction() {
        val binding = PttKeyBinding.forBroadcast("android.intent.action.PTT_DOWN")
        assertEquals("android.intent.action.PTT_UP", binding.upAction)
        assertTrue(binding.matchesBroadcast("android.intent.action.PTT_DOWN", true))
        assertTrue(binding.matchesBroadcast("android.intent.action.PTT_UP", false))
        assertFalse(binding.matchesBroadcast("android.intent.action.PTT_UP", true))
    }

    @Test fun lowercaseHyteraBroadcastLearningDerivesReleaseAction() {
        val binding = PttKeyBinding.forBroadcast("com.hytera.ptt.key.down")
        assertEquals("com.hytera.ptt.key.up", binding.upAction)
        assertTrue(binding.matchesBroadcast("com.hytera.ptt.key.down", true))
        assertTrue(binding.matchesBroadcast("com.hytera.ptt.key.up", false))
    }

    @Test fun defaultBroadcastFormsAndStatePayloadAreValidated() {
        assertEquals(true, PttBroadcastDecoder.isDownAction("PTT_DOWN", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("android.intent.action.PTT_UP", null))
        assertEquals(true, PttBroadcastDecoder.isDownAction("android.intent.action.PTT", true))
        assertEquals(false, PttBroadcastDecoder.isDownAction("android.intent.action.PTT", false))
        assertEquals(null, PttBroadcastDecoder.isDownAction("android.intent.action.OTHER", true))
    }

    @Test fun hyteraBroadcastPairsAreDecodedWithoutLearning() {
        listOf("com.hytera.ptt", "com.hytera.ptt.key", "com.hytera.android.ptt").forEach { prefix ->
            assertEquals(true, PttBroadcastDecoder.isDownAction("$prefix.DOWN", null))
            assertEquals(false, PttBroadcastDecoder.isDownAction("$prefix.UP", null))
        }
        assertEquals(true, PttBroadcastDecoder.isDownAction("com.hytera.ptt.key.down", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("com.hytera.ptt.key.up", null))
    }

    @Test fun manualKeyCodeInputRejectsOutOfRangeValues() {
        assertEquals(634, PttKeyBinding.fromManualKeyCode("634")?.keyCode)
        assertEquals(null, PttKeyBinding.fromManualKeyCode("0"))
        assertEquals(null, PttKeyBinding.fromManualKeyCode("abc"))
        assertEquals(null, PttKeyBinding.fromManualKeyCode("65536"))
    }

    @Test fun hyteraBluetoothBroadcastPairsAreDecoded() {
        assertEquals(true, PttBroadcastDecoder.isDownAction("com.hytera.bt.ptt.DOWN", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("com.hytera.bt.ptt.UP", null))
        assertEquals(true, PttBroadcastDecoder.isDownAction("com.hytera.bluetooth.ptt.down", null))
        assertEquals(false, PttBroadcastDecoder.isDownAction("com.hytera.bluetooth.ptt.up", null))
    }

    @Test fun hfpVendorAtCommandsAreParsedAndReleaseInferred() {
        val press = BluetoothPttProtocol.parseHfpVendorEvent("+PTT", listOf("P"))
        assertNotNull(press)
        assertEquals(true, press?.isDown)
        assertEquals("+PTT=P", press?.payload)
        assertEquals("+PTT=R", BluetoothPttProtocol.inferReleasePayload(press!!.payload))

        val release = BluetoothPttProtocol.parseHfpVendorEvent("+PTT", listOf("R"))
        assertEquals(false, release?.isDown)
        assertEquals("+PTT=R", release?.payload)

        val xeventDown = BluetoothPttProtocol.parseHfpVendorEvent("+XEVENT", listOf("TALK", 1))
        assertEquals(true, xeventDown?.isDown)
        assertEquals("+XEVENT=TALK,0", BluetoothPttProtocol.inferReleasePayload(xeventDown!!.payload))
    }

    @Test fun sppAsciiAndBinaryFramesAreParsedAndMatched() {
        val asciiFrames = BluetoothPttProtocol.parseSppChunk("+PTT=P\r\n+PTT=R\r\n".toByteArray())
        assertEquals(listOf("+PTT=P", "+PTT=R"), asciiFrames)
        assertEquals(true, BluetoothPttProtocol.inferSppPressState("+PTT=P"))
        assertEquals(false, BluetoothPttProtocol.inferSppPressState("+PTT=R"))
        assertEquals("AT+PTT=0", BluetoothPttProtocol.inferReleasePayload("AT+PTT=1"))

        val binaryFrames = BluetoothPttProtocol.parseSppChunk(byteArrayOf(0xFE.toByte(), 0x04, 0x01))
        assertEquals(listOf("FE0401"), binaryFrames)
        assertEquals("FE0400", BluetoothPttProtocol.inferReleasePayload("FE0401"))

        val binding = PttKeyBinding(
            btTransport = BluetoothPttTransport.SPP,
            btDeviceAddress = "64:69:BC:11:22:33",
            btDeviceName = "Hytera SM27W2",
            btDownPayload = "FE0401",
            btUpPayload = "FE0400",
        )
        assertEquals(true, BluetoothPttProtocol.matchPayload(binding, "fe0401"))
        assertEquals(false, BluetoothPttProtocol.matchPayload(binding, "FE0400"))
        assertNull(BluetoothPttProtocol.matchPayload(binding, "FE0402"))
        assertTrue(binding.bluetoothSummary()!!.contains("Hytera SM27W2"))
    }

    @Test fun bleGattHexInferenceAndIgnoredSystemCharacteristics() {
        assertEquals("00", BluetoothPttProtocol.inferBleReleaseHex("01"))
        assertEquals("0000", BluetoothPttProtocol.inferBleReleaseHex("0100"))
        assertEquals("AA00", BluetoothPttProtocol.inferBleReleaseHex("AA01"))
        assertTrue(BluetoothPttProtocol.isIgnoredBleCharacteristic("00002a19-0000-1000-8000-00805f9b34fb"))
        assertFalse(BluetoothPttProtocol.isIgnoredBleCharacteristic("0000ffe1-0000-1000-8000-00805f9b34fb"))

        val bleBinding = PttKeyBinding(
            btTransport = BluetoothPttTransport.BLE_GATT,
            btDeviceAddress = "64:69:BC:AA:BB:CC",
            btDeviceName = "Hytera POA47",
            btCharacteristicUuid = "0000ffe1-0000-1000-8000-00805f9b34fb",
            btDownPayload = "01",
            btUpPayload = "00",
        )
        assertTrue(bleBinding.isBound)
        assertEquals(true, BluetoothPttProtocol.matchPayload(bleBinding, "01"))
        assertEquals(false, BluetoothPttProtocol.matchPayload(bleBinding, "00"))
        assertTrue(bleBinding.bluetoothSummary()!!.contains("FFE1"))
    }

    @Test fun hyteraMediaNextPreviousSplitBindingMatchesBothKeyCodes() {
        val mediaBinding = PttKeyBinding(
            keyCode = 87,
            releaseKeyCode = 88,
            btTransport = BluetoothPttTransport.MEDIA_BUTTON,
            btDeviceName = "Hytera RSM",
        )
        assertTrue(mediaBinding.isBound)
        assertTrue(mediaBinding.matchesKey(87))
        assertTrue(mediaBinding.matchesKey(88))
        assertFalse(mediaBinding.matchesKey(85))
        assertEquals("蓝牙媒体键 (键值 87/88) · Hytera RSM", mediaBinding.bluetoothSummary())
    }

    @Test fun smartPttSppNulTerminatedAndAtDialectsAreDecoded() {
        assertEquals(listOf("C:BRGIN*"), BluetoothPttProtocol.parseSppChunk("C:BRGIN*\u0000".toByteArray()))
        assertEquals(listOf("C:END*"), BluetoothPttProtocol.parseSppChunk("C:END*\u0000".toByteArray()))
        assertEquals(true, BluetoothPttProtocol.inferSppPressState("C:BRGIN*"))
        assertEquals(false, BluetoothPttProtocol.inferSppPressState("C:END*"))
        assertEquals("C:END*", BluetoothPttProtocol.inferReleasePayload("C:BRGIN*"))

        assertEquals(true, BluetoothPttProtocol.inferSppPressState("AT+P=P"))
        assertEquals(false, BluetoothPttProtocol.inferSppPressState("AT+R=R"))
        assertEquals("AT+R=R", BluetoothPttProtocol.inferReleasePayload("AT+P=P"))
    }

    @Test fun smartPttHfpXeventSingleArgPttDownUpAreDecoded() {
        val down = BluetoothPttProtocol.parseHfpVendorEvent("+XEVENT", listOf("PTT_DOWN"))
        assertNotNull(down)
        assertEquals(true, down?.isDown)
        assertEquals("+XEVENT=PTT_DOWN", down?.payload)
        assertEquals("+XEVENT=PTT_UP", BluetoothPttProtocol.inferReleasePayload(down!!.payload))

        val up = BluetoothPttProtocol.parseHfpVendorEvent("+XEVENT", listOf("PTT_UP"))
        assertEquals(false, up?.isDown)

        // Apple HFP battery / accessory telemetry (e.g. AIRTWS +IPHONEACCEV=1,1,9) must be ignored
        assertNull(BluetoothPttProtocol.parseHfpVendorEvent("+IPHONEACCEV", listOf(1, 1, 9)))
        assertNull(BluetoothPttProtocol.parseHfpVendorEvent("+IPHONEACCEV", listOf(1, 1, 1)))
        assertNull(BluetoothPttProtocol.parseHfpVendorEvent("+XAPL", listOf("0000-0000-0100", 2)))
        assertNull(BluetoothPttProtocol.parseHfpVendorEvent("+XEVENT", listOf("BATTERY", 5, 5, 0, 0)))
        assertTrue(BluetoothPttProtocol.isIgnoredHfpVendorCommand("+IPHONEACCEV"))
    }

    @Test fun smartPttBlePttZVerifyAndVendorPayloadsAreDecoded() {
        // MAC: 12:34:56:78:9A:BC
        // Expected: 23 02 67 01 22 03, (0x12|0x23)=0x33, (0x34&0x67)=0x24, (0x56^0x22)=0x74, (0x78+0x9A+0xBC)&0xFF=0xCE
        val verify = BluetoothPttProtocol.buildPttZVerifyPayload("12:34:56:78:9A:BC")
        assertNotNull(verify)
        assertEquals("230267012203332474CE", BluetoothPttProtocol.encodeHex(verify!!))

        assertTrue(BluetoothPttProtocol.isKnownBlePttService("00004100-0000-1000-8000-00805f9b34fb"))
        assertTrue(BluetoothPttProtocol.isKnownBlePttCharacteristic("00004102-0000-1000-8000-00805f9b34fb"))
        assertTrue(BluetoothPttProtocol.isKnownBlePttCharacteristic("14c56166-6888-4089-b0ce-269d098fe528"))

        assertEquals(true, BluetoothPttProtocol.inferBlePressState("ELET-PTT-01", "ELET1".toByteArray()))
        assertEquals(false, BluetoothPttProtocol.inferBlePressState("ELET-PTT-01", "ELET2".toByteArray()))
        assertEquals(true, BluetoothPttProtocol.inferBlePressState("BTctr_01", byteArrayOf(0x00, 0x00, 0x01)))
        assertEquals(false, BluetoothPttProtocol.inferBlePressState("BTctr_01", byteArrayOf(0x00, 0x00, 0x00)))
        assertEquals(true, BluetoothPttProtocol.inferBlePressState("PTT-Z", byteArrayOf(0x01)))
        assertEquals(false, BluetoothPttProtocol.inferBlePressState("PTT-Z", byteArrayOf(0x00)))
    }
}
