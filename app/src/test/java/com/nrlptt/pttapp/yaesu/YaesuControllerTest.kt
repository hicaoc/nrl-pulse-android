package com.nrlptt.pttapp.yaesu

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YaesuControllerTest {
    @Test fun helloCapsStateAckAndEventsUpdateState() {
        val sent = mutableListOf<String>()
        val controller = YaesuController(sent::add)
        controller.attach()
        assertTrue(controller.handleIncoming("""[json]{"kind":"radio","op":"hello","radio_model":"FT-DX10","radio_caps":{"modes":["USB","LSB"],"freq_range_hz":[1000000,30000000]}}"""))
        assertEquals(YaesuConnection.CONNECTED, controller.state.value.connection)
        assertEquals("FT-DX10", controller.state.value.radioModel)
        assertEquals(listOf("USB", "LSB"), controller.state.value.modes)
        controller.handleIncoming("""[json]{"kind":"radio","op":"state","hz":14074000,"mode":"USB","bw":2500,"smeter":9,"tx":true,"swr":1.2}""")
        assertEquals(14074000, controller.state.value.frequencyHz)
        assertEquals(2500, controller.state.value.bandwidthHz)
        assertTrue(controller.state.value.isTransmitting)
        controller.handleIncoming("""[json]{"kind":"radio","op":"event","name":"cat_timeout"}""")
        assertTrue(controller.state.value.lastError!!.contains("cat_timeout"))
        controller.close()
    }
    @Test fun outgoingCommandsUseJsonPrefixReqAndManualPtt() {
        val sent = mutableListOf<String>()
        val controller = YaesuController(sent::add)
        controller.attach()
        sent.clear()
        controller.setFrequency(7080000)
        controller.setMode("LSB")
        controller.setParam("nb", true)
        controller.sendRawCat("FA;")
        controller.setManualPtt(true)
        val messages = sent.map { JSONObject(it.removePrefix("[json]")) }
        assertEquals(listOf("set_freq", "set_mode", "set_param", "cat", "ptt"), messages.map { it.getString("op") })
        assertTrue(messages.all { it.getString("kind") == "radio" && it.getString("req").isNotBlank() })
        assertEquals(7080000, messages[0].getLong("hz"))
        assertTrue(messages.last().getBoolean("tx"))
        controller.close()
        assertEquals("app_inactive", JSONObject(sent.last().removePrefix("[json]")).getString("op"))
    }
    @Test fun getParamAckCorrelationAndSilentFailure() {
        val sent = mutableListOf<String>()
        val controller = YaesuController(sent::add)
        controller.attach()
        controller.getParam("dnr_level")
        val request = sent.last().removePrefix("[json]")
        val req = JSONObject(request).getString("req")
        controller.handleIncoming("""[json]{"kind":"radio","op":"ack","req":"$req","ok":true,"data":"7"}""")
        assertEquals(7, controller.state.value.dnrLevel)
        controller.getParam("nb")
        val req2 = JSONObject(sent.last().removePrefix("[json]")).getString("req")
        controller.handleIncoming("""[json]{"kind":"radio","op":"ack","req":"$req2","ok":false,"err":"unsupported"}""")
        assertNull(controller.state.value.lastError)
        controller.close()
    }
    @Test fun malformedAndOrdinaryChatIgnored() {
        val controller = YaesuController({})
        assertFalse(controller.handleIncoming("hello"))
        assertFalse(controller.handleIncoming("[json]not-json"))
        assertFalse(controller.handleIncoming("[json]{\"kind\":\"chat\",\"op\":\"hello\"}"))
        assertEquals(YaesuConnection.DETACHED, controller.state.value.connection)
        controller.close()
    }
    @Test fun detachStopsOldHeartbeatAndDelayedInitialParams() {
        val sent = mutableListOf<String>()
        val controller = YaesuController(sent::add)
        controller.attach(); controller.detach()
        val count = sent.size
        Thread.sleep(1100)
        assertEquals(count, sent.size)
        controller.close()
    }
    @Test fun tuningSegmentsAccelerationAndRangeClamp() {
        val range = 1_000_000L..30_000_000L
        assertEquals(15_000_000, YaesuTuner.tune(14_000_000, "MHz", 1, range))
        assertEquals(14_001_000, YaesuTuner.tune(14_000_000, "kHz", 1, range))
        assertEquals(30_000_000, YaesuTuner.tune(29_999_000, "Hz", 2000, range))
        assertEquals(1, YaesuTuner.acceleration(20f))
        assertEquals(10, YaesuTuner.acceleration(100f))
        assertEquals(100, YaesuTuner.acceleration(-200f))
        assertEquals(Triple(14L, 270L, 0L), YaesuTuner.parts(14_270_000))
    }
    @Test fun keypadClearBackspaceConfirmAndRange() {
        val keypad = YaesuFrequencyKeypad(1_000_000L..30_000_000L)
        "14074000".forEach(keypad::input)
        assertEquals(14074000L, keypad.confirm())
        keypad.backspace()
        assertEquals(1407400L, keypad.confirm())
        keypad.clear()
        assertNull(keypad.confirm())
        "99999999".forEach(keypad::input)
        assertNull(keypad.confirm())
    }
}
