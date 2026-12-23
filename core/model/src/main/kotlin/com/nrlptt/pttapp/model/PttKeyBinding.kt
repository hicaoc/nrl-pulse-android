package com.nrlptt.pttapp.model

import java.util.Locale

enum class BluetoothPttTransport {
    NONE,
    MEDIA_BUTTON,
    HFP_AT,
    SPP,
    BLE_GATT,
}

data class PttKeyBinding(
    val keyCode: Int? = null,
    val downAction: String? = null,
    val upAction: String? = null,
    val releaseKeyCode: Int? = null,
    val btTransport: BluetoothPttTransport = BluetoothPttTransport.NONE,
    val btDeviceAddress: String? = null,
    val btDeviceName: String? = null,
    val btCharacteristicUuid: String? = null,
    val btDownPayload: String? = null,
    val btUpPayload: String? = null,
) {
    val isBound: Boolean
        get() = keyCode != null || downAction != null || btTransport != BluetoothPttTransport.NONE

    fun matchesKey(value: Int): Boolean = keyCode == value || releaseKeyCode == value

    fun matchesBroadcast(action: String, isDown: Boolean): Boolean = when {
        isDown && downAction == action -> true
        !isDown && upAction == action -> true
        downAction == action && upAction == null -> true
        else -> false
    }

    fun bluetoothSummary(): String? = when (btTransport) {
        BluetoothPttTransport.NONE -> null
        BluetoothPttTransport.MEDIA_BUTTON -> {
            val down = keyCode?.toString() ?: "?"
            val up = releaseKeyCode?.toString()
            val keyPart = if (up != null && up != down) "键值 $down/$up" else "键值 $down"
            val dev = btDeviceName?.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
            "蓝牙媒体键 ($keyPart)$dev"
        }
        BluetoothPttTransport.HFP_AT -> {
            val cmd = btCharacteristicUuid.orEmpty().ifBlank { "AT" }
            val down = btDownPayload.orEmpty()
            val up = btUpPayload.orEmpty()
            val payload = if (up.isNotBlank()) "$down/$up" else down
            val dev = btDeviceName?.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
            "蓝牙 HFP ($cmd: $payload)$dev"
        }
        BluetoothPttTransport.SPP -> {
            val dev = btDeviceName?.takeIf(String::isNotBlank) ?: btDeviceAddress.orEmpty().ifBlank { "蓝牙手咪" }
            val down = btDownPayload.orEmpty()
            val up = btUpPayload.orEmpty()
            val payload = if (up.isNotBlank()) "$down / $up" else down
            "蓝牙串口 SPP: $dev ($payload)"
        }
        BluetoothPttTransport.BLE_GATT -> {
            val dev = btDeviceName?.takeIf(String::isNotBlank) ?: btDeviceAddress.orEmpty().ifBlank { "BLE手咪" }
            val shortUuid = btCharacteristicUuid.orEmpty().takeIf(String::isNotBlank)
                ?.removePrefix("0000")?.substringBefore('-')?.uppercase(Locale.ROOT).orEmpty()
            val down = btDownPayload.orEmpty()
            val up = btUpPayload.orEmpty()
            val payload = if (up.isNotBlank()) "$down/$up" else down
            "蓝牙 BLE: $dev (${if (shortUuid.isNotEmpty()) "$shortUuid: " else ""}$payload)"
        }
    }

    companion object {
        const val HYTERA_P60_KEY_CODE = 634

        fun fromManualKeyCode(raw: String): PttKeyBinding? = raw.trim().toIntOrNull()
            ?.takeIf { it in 1..65535 }?.let(::PttKeyBinding)

        fun forBroadcast(action: String, keyCode: Int? = null): PttKeyBinding {
            val upAction = when {
                action.endsWith("_DOWN") -> action.removeSuffix("_DOWN") + "_UP"
                action.endsWith(".DOWN") -> action.removeSuffix(".DOWN") + ".UP"
                action.endsWith("_down") -> action.removeSuffix("_down") + "_up"
                action.endsWith(".down") -> action.removeSuffix(".down") + ".up"
                else -> null
            }
            return PttKeyBinding(keyCode, action, upAction)
        }
    }
}

object PttBroadcastDecoder {
    fun isDownAction(action: String, state: Boolean?): Boolean? {
        if (action == "android.intent.action.PTT") return state
        return when (action) {
            "PTT_DOWN", "android.intent.action.PTT_DOWN",
            "com.hytera.ptt.DOWN", "com.hytera.ptt.key.down", "com.hytera.ptt.key.DOWN",
            "com.hytera.android.ptt.DOWN", "com.hytera.bt.ptt.DOWN", "com.hytera.bluetooth.ptt.DOWN",
            "com.hytera.bt.ptt.down", "com.hytera.bluetooth.ptt.down" -> true
            "PTT_UP", "android.intent.action.PTT_UP",
            "com.hytera.ptt.UP", "com.hytera.ptt.key.up", "com.hytera.ptt.key.UP",
            "com.hytera.android.ptt.UP", "com.hytera.bt.ptt.UP", "com.hytera.bluetooth.ptt.UP",
            "com.hytera.bt.ptt.up", "com.hytera.bluetooth.ptt.up" -> false
            else -> null
        }
    }
}

data class BluetoothPttSignal(
    val isDown: Boolean?,
    val command: String,
    val payload: String,
)

object BluetoothPttProtocol {
    private val KNOWN_HFP_PTT_COMMANDS = setOf(
        "+PTT", "PTT", "+BTPTT", "BTPTT", "+PTTE", "+PTTP", "+PTTR",
        "+XEVENT", "+HYTERA", "+HYT", "+KEY", "+BTN", "+CSIP",
    )

    private val IGNORED_BLE_SHORT_UUIDS = setOf(
        "2a19", // Battery Level
        "2a00", // Device Name
        "2a01", // Appearance
        "2a05", // Service Changed
        "2a29", // Manufacturer Name
        "2a24", // Model Number
        "2a25", // Serial Number
        "2a26", // Firmware Revision
        "2a27", // Hardware Revision
        "2a28", // Software Revision
    )

    fun encodeHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    fun isIgnoredBleCharacteristic(uuid: String): Boolean {
        val normalized = uuid.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return true
        val shortId = if (normalized.startsWith("0000") && normalized.endsWith("-0000-1000-8000-00805f9b34fb")) {
            normalized.substring(4, 8)
        } else {
            normalized
        }
        return shortId in IGNORED_BLE_SHORT_UUIDS
    }

    fun parseHfpVendorEvent(command: String?, args: List<Any?>): BluetoothPttSignal? {
        val normalizedCmd = command?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (normalizedCmd.isEmpty()) return null
        val joinedArgs = args.filterNotNull().joinToString(",") { it.toString().trim() }.uppercase(Locale.ROOT)
        val payload = if (joinedArgs.isNotEmpty()) "$normalizedCmd=$joinedArgs" else normalizedCmd
        val inferred = inferStateFromText(normalizedCmd, joinedArgs)
        return BluetoothPttSignal(isDown = inferred, command = normalizedCmd, payload = payload)
    }

    fun isBuiltInHfpPttCommand(command: String): Boolean =
        command.trim().uppercase(Locale.ROOT) in KNOWN_HFP_PTT_COMMANDS

    fun parseSppChunk(bytes: ByteArray): List<String> {
        if (bytes.isEmpty()) return emptyList()
        val isMostlyPrintable = bytes.all { b ->
            val v = b.toInt() and 0xFF
            v == 0x0A || v == 0x0D || v == 0x09 || v in 0x20..0x7E
        }
        if (isMostlyPrintable) {
            val text = bytes.toString(Charsets.UTF_8)
            val lines = text.split('\r', '\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) return lines
        }
        val hex = encodeHex(bytes)
        return if (hex.isNotEmpty()) listOf(hex) else emptyList()
    }

    fun inferSppPressState(frame: String): Boolean? {
        val trimmed = frame.trim().uppercase(Locale.ROOT)
        if (trimmed.isEmpty()) return null
        // Exact known ASCII PTT tokens
        when {
            trimmed.endsWith("=P") || trimmed.endsWith("_P") || trimmed.endsWith("PTTP") ||
                trimmed.endsWith("PTT_DOWN") || trimmed.endsWith("PTT=1") || trimmed.endsWith("PTT=ON") ||
                trimmed.endsWith("PTT=DOWN") || trimmed.endsWith("PTT=PRESS") || trimmed == "AT+PTT=1" ||
                trimmed == "+PTT=P" || trimmed == "PTT+" -> return true
            trimmed.endsWith("=R") || trimmed.endsWith("_R") || trimmed.endsWith("PTTR") ||
                trimmed.endsWith("PTT_UP") || trimmed.endsWith("PTT=0") || trimmed.endsWith("PTT=OFF") ||
                trimmed.endsWith("PTT=UP") || trimmed.endsWith("PTT=RELEASE") || trimmed == "AT+PTT=0" ||
                trimmed == "+PTT=R" || trimmed == "PTT-" -> return false
        }
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx > 0) {
            return inferStateFromText(trimmed.substring(0, eqIdx), trimmed.substring(eqIdx + 1))
        }
        return null
    }

    fun inferReleasePayload(downPayload: String): String? {
        val trimmed = downPayload.trim()
        if (trimmed.isEmpty()) return null
        val upper = trimmed.uppercase(Locale.ROOT)
        return when {
            upper.endsWith("=P") -> trimmed.dropLast(1) + "R"
            upper.endsWith("=1") -> trimmed.dropLast(1) + "0"
            upper.endsWith(",1") -> trimmed.dropLast(1) + "0"
            upper.endsWith("_DOWN") -> trimmed.dropLast(5) + "_UP"
            upper.endsWith(".DOWN") -> trimmed.dropLast(5) + ".UP"
            upper.endsWith("=DOWN") -> trimmed.dropLast(4) + "UP"
            upper.endsWith("=PRESS") -> trimmed.dropLast(5) + "RELEASE"
            upper.endsWith("=ON") -> trimmed.dropLast(2) + "OFF"
            upper.endsWith("PTTP") -> trimmed.dropLast(1) + "R"
            upper == "PTT+" -> "PTT-"
            upper == "P" -> "R"
            upper == "1" -> "0"
            upper == "DOWN" -> "UP"
            upper == "PRESS" -> "RELEASE"
            upper == "ON" -> "OFF"
            isEvenHex(upper) -> inferBleReleaseHex(upper)
            else -> null
        }
    }

    fun inferBleReleaseHex(downHex: String): String? {
        val upper = downHex.trim().uppercase(Locale.ROOT)
        if (!isEvenHex(upper) || upper.isEmpty()) return null
        if (upper.all { it == '0' }) return null
        return when {
            upper == "01" -> "00"
            upper == "0100" -> "0000"
            upper == "0001" -> "0000"
            upper == "FF" -> "00"
            upper.endsWith("01") && upper.length <= 16 -> upper.dropLast(2) + "00"
            else -> "0".repeat(upper.length)
        }
    }

    fun matchPayload(binding: PttKeyBinding, payload: String): Boolean? {
        val incoming = payload.trim().uppercase(Locale.ROOT)
        if (incoming.isEmpty()) return null
        val down = binding.btDownPayload?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val up = binding.btUpPayload?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (down.isNotEmpty() && incoming == down) return true
        if (up.isNotEmpty() && incoming == up) return false
        if (down.isNotEmpty() && up.isEmpty() && isEvenHex(incoming) && incoming.all { it == '0' }) {
            return false
        }
        return null
    }

    private fun inferStateFromText(cmd: String, arg: String): Boolean? {
        if (cmd.endsWith("PTTP")) return true
        if (cmd.endsWith("PTTR")) return false
        if (arg.isEmpty()) return null
        val tokens = arg.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val last = tokens.lastOrNull() ?: return null
        return when (last) {
            "P", "1", "DOWN", "PRESS", "PRESSED", "ON", "TRUE", "START" -> true
            "R", "0", "UP", "RELEASE", "RELEASED", "OFF", "FALSE", "STOP" -> false
            else -> null
        }
    }

    private fun isEvenHex(value: String): Boolean =
        value.length >= 2 && value.length % 2 == 0 && value.all { it in '0'..'9' || it in 'A'..'F' }

    private const val HEX_CHARS = "0123456789ABCDEF"
}
