package com.nrlptt.pttapp.protocol.at

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtCatalogTest {
    @Test fun catalogContainsAll185ReferenceCommandsWithoutDuplicates() {
        assertEquals(185, AtCatalog.all.size)
        assertEquals(185, AtCatalog.byId.size)
        listOf("AT+1W_FREQ", "AT+PLAY_ID", "AT+READ", "AT+VER", "AT+REBOOT", "AT+TOP", "AT+SSTV").forEach { assertNotNull(AtCatalog.byId[it]) }
    }
    @Test fun inputKindsAndDefaultsMatchReference() {
        assertEquals(AtValueKind.OnOff, AtCatalog.byId.getValue("AT+APRS").kind)
        assertEquals(AtValueKind.Dcd, AtCatalog.byId.getValue("AT+DCD").kind)
        assertEquals(AtValueKind.EnableDisable, AtCatalog.byId.getValue("AT+PTT_EN").kind)
        assertEquals(AtValueKind.HighLow, AtCatalog.byId.getValue("AT+PW").kind)
        assertEquals(AtValueKind.Server, AtCatalog.byId.getValue("AT+D_IP").kind)
        assertEquals(AtValueKind.Numeric(0, 100), AtCatalog.byId.getValue("AT+VOLUME").kind)
        assertEquals(AtValueKind.Numeric(0, 255), AtCatalog.byId.getValue("AT+SSID").kind)
        assertEquals(AtValueKind.ReadOnly, AtCatalog.byId.getValue("AT+PHY").kind)
        assertEquals("", AtCatalog.byId.getValue("AT+VOLUME").defaultValue)
        assertEquals("?", AtCatalog.byId.getValue("AT+VER").defaultValue)
    }
    @Test fun firmwareEnumsAndRanges() {
        assertEquals(AtValueKind.Options(listOf("G711", "OPUS")), AtCatalog.byId.getValue("AT+CODEC").kind)
        assertEquals(AtValueKind.Options(listOf("NRL", "ESPNOW", "FMO")), AtCatalog.byId.getValue("AT+PTT_MODE").kind)
        assertEquals(AtValueKind.Options(listOf("SPK", "BT")), AtCatalog.byId.getValue("AT+OUTPUT").kind)
        assertEquals(AtValueKind.Options(listOf("LOCAL", "NET", "BOTH")), AtCatalog.byId.getValue("AT+TARGET").kind)
        assertEquals(AtValueKind.Numeric(5, 3600), AtCatalog.byId.getValue("AT+PTT_TIMEOUT").kind)
        assertEquals(AtValueKind.Numeric(0, 5000), AtCatalog.byId.getValue("AT+TAIL_SUPPRESS").kind)
    }
    @Test fun replyParserPreservesValuesAndUnknownCommands() {
        val values = AtReplyParser.parse("NRL-ESP32\r\nAT+VOLUME=32\r\nAT+AMSG=HELLO=WORLD\r\nAT+UNKNOWN=7\r\nAT+PW=H\r\n")
        assertEquals("32", values["AT+VOLUME"])
        assertEquals("HELLO=WORLD", values["AT+AMSG"])
        assertEquals("7", values["AT+UNKNOWN"])
        val commands = AtReplyParser.commands(mapOf("AT+VOLUME" to "32", "AT+CUSTOM" to "A=B", "AT+ERR" to "UNKNOWN"))
        val custom = commands.single { it.id == "AT+CUSTOM" }
        assertEquals("", custom.summary)
        assertEquals(AtValueKind.Text, custom.kind)
        assertEquals("A=B", custom.defaultValue)
        assertFalse(commands.any { it.id == "AT+ERR" })
    }
    @Test fun duplicateNormalizedKeysDoNotCrash() {
        val commands = AtReplyParser.commands(linkedMapOf("WIFI_IP" to "192.168.1.10", "AT+WIFI_IP" to "192.168.1.20", "call" to "BG4QG", "AT+CALL" to "BH4RPN"))
        assertEquals(1, commands.count { it.id == "AT+WIFI_IP" })
        assertEquals(1, commands.count { it.id == "AT+CALL" })
    }
    @Test fun sensitiveDetectionRedactionAndOtherDeviceFiltering() {
        listOf("AT+WIFI_SSID", "wifi_ssid=HomeWiFi", "at+wifi_pass=secret", "WIFI_PASSWORD").forEach { assertTrue(AtCatalog.isSensitive(it)) }
        assertFalse(AtCatalog.isSensitive("AT+WIFI_IP"))
        val text = "AT+WIFI_PASS=secret\r\nAT+VOLUME=32"
        assertFalse(AtReplyParser.redact(text).contains("secret"))
        val values = mapOf("AT+WIFI_PASS" to "secret", "AT+VOLUME" to "32")
        assertFalse(AtReplyParser.visibleCommands(values, false).any { it.id == "AT+WIFI_PASS" })
        assertTrue(AtReplyParser.visibleCommands(values, true).any { it.id == "AT+WIFI_PASS" })
    }
    @Test fun typedValidationAndActionOnlyDetection() {
        assertEquals("AT+VOLUME=32", AtCatalog.build("volume", "32"))
        assertTrue(runCatching { AtCatalog.build("AT+VOLUME", "101") }.isFailure)
        assertEquals("AT+CODEC=OPUS", AtCatalog.build("codec", "opus"))
        assertTrue(runCatching { AtCatalog.build("AT+PHY", "x") }.isFailure)
        assertTrue(AtCatalog.isActionOnly("reboot=1"))
        assertFalse(AtCatalog.isActionOnly("AT+VOLUME=32"))
    }
}
