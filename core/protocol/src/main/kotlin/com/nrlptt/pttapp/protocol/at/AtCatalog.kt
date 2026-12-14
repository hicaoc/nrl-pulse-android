package com.nrlptt.pttapp.protocol.at

sealed class AtValueKind {
    data object Text : AtValueKind()
    data class Options(val values: List<String>) : AtValueKind()
    data class Numeric(val min: Int, val max: Int) : AtValueKind()
    data object OnOff : AtValueKind()
    data object Dcd : AtValueKind()
    data object EnableDisable : AtValueKind()
    data object HighLow : AtValueKind()
    data object Server : AtValueKind()
    data object ReadOnly : AtValueKind()
}

data class AtCommand(val id: String, val summary: String, val kind: AtValueKind = AtValueKind.Text, val defaultValue: String = "")

object AtCatalog {
    val all: List<AtCommand> = AT_CATALOG_DATA
    val byId = all.associateBy(AtCommand::id)
    val sensitiveIds = setOf("AT+WIFI_SSID", "AT+WIFI_PASS", "AT+WIFI_PASSWORD")
    val actionOnlyIds = setOf(
        "AT+REBOOT", "AT+TOP", "AT+PLAY", "AT+PAUSE", "AT+STOP", "AT+NEXT", "AT+PREV", "AT+PREW",
        "AT+REPEAT", "AT+PLAY_ID", "AT+OTACHECK", "AT+OTA", "AT+I2SRESET", "AT+LOOPCHECK", "AT+PACYCLE",
        "AT+HPFTEST", "AT+MEM", "AT+SDMOUNT", "AT+SDFORMAT", "AT+RADIONEXT", "AT+RADIOPREV",
        "AT+APRS_BEACON", "AT+APRS_MSG", "AT+FMO_CALL", "AT+FMO_CANCEL", "AT+MEMBENCH", "AT+PLAYLIST",
    )
    fun normalize(raw: String): String {
        val command = raw.trim().uppercase()
        return if (command.startsWith("AT+")) command else "AT+$command"
    }
    fun isSensitive(raw: String) = sensitiveIds.contains(normalize(raw.substringBefore('=')))
    fun isActionOnly(raw: String) = actionOnlyIds.contains(normalize(raw.substringBefore('=')))
    fun validate(rawCommand: String, value: String): String {
        val id = normalize(rawCommand)
        val command = byId[id] ?: return value
        return when (val kind = command.kind) {
            AtValueKind.ReadOnly -> throw IllegalArgumentException("$id 为只读参数")
            is AtValueKind.Options -> value.uppercase().also { require(it in kind.values) { "$id 可选值为 ${kind.values}" } }
            is AtValueKind.Numeric -> value.toIntOrNull()?.takeIf { it in kind.min..kind.max }?.toString()
                ?: throw IllegalArgumentException("$id 必须为 ${kind.min}–${kind.max} 的数字")
            AtValueKind.OnOff -> value.uppercase().also { require(it in listOf("ON", "OFF")) }
            AtValueKind.Dcd -> value.uppercase().also { require(it in listOf("MANUAL", "SQL", "VOX", "SQL_VOX")) }
            AtValueKind.EnableDisable -> value.uppercase().also { require(it in listOf("ENABLE", "DISABLE")) }
            AtValueKind.HighLow -> value.uppercase().also { require(it in listOf("H", "L", "HIGH", "LOW")) }
            AtValueKind.Server -> value.trim().also { require(it.isNotBlank() && !it.contains("://") && '/' !in it) }
            AtValueKind.Text -> value
        }
    }
    fun build(rawCommand: String, value: String) = "${normalize(rawCommand)}=${validate(rawCommand, value)}"
}

object AtReplyParser {
    fun parse(text: String): Map<String, String> {
        val values = linkedMapOf<String, String>()
        text.lines().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("AT+", true) && '=' in line) {
                val separator = line.indexOf('=')
                values[AtCatalog.normalize(line.substring(0, separator))] = line.substring(separator + 1)
            }
        }
        return values
    }
    fun commands(values: Map<String, String>): List<AtCommand> {
        val normalized = linkedMapOf<String, String>()
        values.forEach { (key, value) -> normalized[AtCatalog.normalize(key)] = value }
        val known = AtCatalog.all.filter { normalized.containsKey(it.id) }
        val extras = normalized.keys.filter { it !in AtCatalog.byId && it != "AT+ERR" }.sorted().map {
            AtCommand(it, "", AtValueKind.Text, normalized[it].orEmpty())
        }
        return known + extras
    }
    fun redact(text: String): String = text.lines().joinToString("\n") { line ->
        if (AtCatalog.isSensitive(line) && '=' in line) line.substringBefore('=') + "=******" else line
    }
    fun visibleCommands(values: Map<String, String>, ownDevice: Boolean): List<AtCommand> =
        commands(if (ownDevice) values else values.filterKeys { !AtCatalog.isSensitive(it) })
}
