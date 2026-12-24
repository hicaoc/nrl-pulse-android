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
    const val PTT_Z_SERVICE_UUID = "00004100-0000-1000-8000-00805f9b34fb"
    const val PTT_Z_VERIFY_CHAR_UUID = "00004103-0000-1000-8000-00805f9b34fb"

    val KNOWN_BLE_PTT_SERVICE_UUIDS = setOf(
        PTT_Z_SERVICE_UUID,
        "8925d23d-03e4-4447-826c-418dadc7f483",
        "0000ffe0-0000-1000-8000-00805f9b34fb",
        "89a8591d-bb19-485b-9f59-58492bc33e24",
        "0000ff01-0000-1000-8000-00805f9b34fb",
        "0000fff0-0000-1000-8000-00805f9b34fb",
        "6e400001-b5a3-f393-e0a9-e50e24dcca9e",
        "00001812-0000-1000-8000-00805f9b34fb",
    )

    val KNOWN_BLE_PTT_NOTIFY_UUIDS = setOf(
        "14c56166-6888-4089-b0ce-269d098fe528",
        "0000ffe1-0000-1000-8000-00805f9b34fb",
        "894c8042-e841-461c-a5c9-5a73d25db08e",
        "0000ff02-0000-1000-8000-00805f9b34fb",
        "00004102-0000-1000-8000-00805f9b34fb",
        "0000fff1-0000-1000-8000-00805f9b34fb",
        "6e400003-b5a3-f393-e0a9-e50e24dcca9e",
    )

    private val KNOWN_HFP_PTT_COMMANDS = setOf(
        "+PTT", "PTT", "+BTPTT", "BTPTT", "+PTTE", "+PTTP", "+PTTR",
        "+XEVENT", "+HYTERA", "+HYT", "+KEY", "+BTN", "+CSIP",
    )

    private val IGNORED_HFP_VENDOR_COMMANDS = setOf(
        "+IPHONEACCEV", "IPHONEACCEV", // Apple HFP battery / dock telemetry (e.g. AIRTWS +IPHONEACCEV=1,1,9)
        "+XAPL", "XAPL",               // Apple accessory identification
        "+APLSIRI", "APLSIRI",         // Apple Siri status
        "+BIEV", "BIEV",               // Bluetooth HFP HF indicator (battery/signal)
        "+BIND", "BIND", "+BIA", "BIA",
        "+CSRSF", "CSRSF",             // CSR supported features
        "+ANDROID", "ANDROID",
        "+CGMI", "+CGMM", "+CIND",
    )

    private val IGNORED_XEVENT_SUBEVENTS = setOf(
        "BATTERY", "USER-AGENT", "AUDIO", "SENSOR", "DON", "DOFF", "DOCK", "SIGNAL",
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

    fun isKnownBlePttService(uuid: String): Boolean =
        uuid.trim().lowercase(Locale.ROOT) in KNOWN_BLE_PTT_SERVICE_UUIDS

    fun isKnownBlePttCharacteristic(uuid: String): Boolean =
        uuid.trim().lowercase(Locale.ROOT) in KNOWN_BLE_PTT_NOTIFY_UUIDS

    /**
     * Builds the 10-byte authentication payload required by PTT-Z BLE buttons/speaker-mics
     * (service `00004100`, verify characteristic `00004103`) before notifications will fire.
     */
    fun buildPttZVerifyPayload(macAddress: String): ByteArray? {
        val parts = macAddress.trim().split(':')
        if (parts.size != 6) return null
        val octets = IntArray(6)
        for (i in 0 until 6) {
            val v = parts[i].toIntOrNull(16) ?: return null
            if (v !in 0..0xFF) return null
            octets[i] = v
        }
        return byteArrayOf(
            0x23.toByte(),
            0x02.toByte(),
            0x67.toByte(),
            0x01.toByte(),
            0x22.toByte(),
            0x03.toByte(),
            (octets[0] or 0x23).toByte(),
            (octets[1] and 0x67).toByte(),
            (octets[2] xor 0x22).toByte(),
            ((octets[3] + octets[4] + octets[5]) and 0xFF).toByte(),
        )
    }

    /**
     * Decodes built-in BLE PTT button/speaker-mic payloads (ELET-PTT, BTctr_, PTT-Z, and standard
     * single-byte 0x01/0x00 notifications on known PoC BLE characteristics).
     */
    fun inferBlePressState(deviceName: String?, bytes: ByteArray): Boolean? {
        if (bytes.isEmpty()) return null
        val name = deviceName.orEmpty().trim()
        if (name.startsWith("ELET-PTT", ignoreCase = true)) {
            val text = bytes.toString(Charsets.UTF_8).trim().trimEnd('\u0000')
            return when {
                text.equals("ELET1", ignoreCase = true) -> true
                text.equals("ELET2", ignoreCase = true) -> false
                else -> null
            }
        }
        if (name.startsWith("BTctr_", ignoreCase = true) && bytes.size >= 3) {
            return (bytes[2].toInt() and 0xFF) == 1
        }
        // Standard PoC BLE PTT notification: first byte 0x01 = press, 0x00 = release
        if (bytes.size == 1 || (bytes.size == 2 && bytes[1].toInt() == 0)) {
            return when (bytes[0].toInt() and 0xFF) {
                1 -> true
                0 -> false
                else -> null
            }
        }
        // Text-based BLE UART PTT (e.g. Nordic UART / FFE1 ASCII modules)
        val frames = parseSppChunk(bytes)
        for (frame in frames) {
            inferSppPressState(frame)?.let { return it }
        }
        return null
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

    fun isIgnoredHfpVendorCommand(command: String?, args: List<Any?> = emptyList()): Boolean {
        val normalizedCmd = command?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (normalizedCmd.isEmpty()) return true
        if (normalizedCmd in IGNORED_HFP_VENDOR_COMMANDS) return true
        if (normalizedCmd == "+XEVENT" || normalizedCmd == "XEVENT") {
            val firstArg = args.firstOrNull()?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (firstArg in IGNORED_XEVENT_SUBEVENTS) return true
        }
        return false
    }

    fun parseHfpVendorEvent(command: String?, args: List<Any?>): BluetoothPttSignal? {
        if (isIgnoredHfpVendorCommand(command, args)) return null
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
        // Many Chinese Bluetooth speaker-mics append a trailing NUL (0x00) to ASCII frames
        // (e.g. "C:BRGIN*\0", "+PTT=P\r\0"). Trim trailing NULs before checking printability.
        var effectiveLen = bytes.size
        while (effectiveLen > 0 && bytes[effectiveLen - 1].toInt() == 0) {
            effectiveLen--
        }
        if (effectiveLen > 0) {
            var allPrintable = true
            for (i in 0 until effectiveLen) {
                val v = bytes[i].toInt() and 0xFF
                if (v != 0x00 && v != 0x0A && v != 0x0D && v != 0x09 && v !in 0x20..0x7E) {
                    allPrintable = false
                    break
                }
            }
            if (allPrintable) {
                val text = String(bytes, 0, effectiveLen, Charsets.UTF_8)
                val lines = text.split('\r', '\n', '\u0000')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (lines.isNotEmpty()) return lines
            }
        }
        val hex = encodeHex(bytes)
        return if (hex.isNotEmpty()) listOf(hex) else emptyList()
    }

    fun inferSppPressState(frame: String): Boolean? {
        val trimmed = frame.trim().uppercase(Locale.ROOT)
        if (trimmed.isEmpty()) return null
        // Exact known ASCII PTT tokens (including SmartPTT/PoC RSM dialects)
        when {
            trimmed == "C:BRGIN*" || trimmed == "C:BEGIN*" ||
                trimmed == "AT+P=P" || trimmed == "+PTT=P" || trimmed == "AT+PTT=P" ||
                trimmed == "AT+PTT=1" || trimmed == "PTT+" || trimmed == "+PTTP" ||
                trimmed.endsWith("=P") || trimmed.endsWith("_P") || trimmed.endsWith("PTTP") ||
                trimmed.endsWith("PTT_DOWN") || trimmed.endsWith("PTT=1") || trimmed.endsWith("PTT=ON") ||
                trimmed.endsWith("PTT=DOWN") || trimmed.endsWith("PTT=PRESS") -> return true
            trimmed == "C:END*" ||
                trimmed == "AT+R=R" || trimmed == "+PTT=R" || trimmed == "AT+PTT=R" ||
                trimmed == "AT+PTT=0" || trimmed == "PTT-" || trimmed == "+PTTR" ||
                trimmed.endsWith("=R") || trimmed.endsWith("_R") || trimmed.endsWith("PTTR") ||
                trimmed.endsWith("PTT_UP") || trimmed.endsWith("PTT=0") || trimmed.endsWith("PTT=OFF") ||
                trimmed.endsWith("PTT=UP") || trimmed.endsWith("PTT=RELEASE") -> return false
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
            upper == "C:BRGIN*" || upper == "C:BEGIN*" -> "C:END*"
            upper == "AT+P=P" -> "AT+R=R"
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
        return when {
            last in setOf("P", "1", "DOWN", "PRESS", "PRESSED", "ON", "TRUE", "START", "PTT_DOWN", "TALK_DOWN") ||
                last.endsWith("_DOWN") -> true
            last in setOf("R", "0", "UP", "RELEASE", "RELEASED", "OFF", "FALSE", "STOP", "PTT_UP", "TALK_UP") ||
                last.endsWith("_UP") -> false
            else -> null
        }
    }

    private fun isEvenHex(value: String): Boolean =
        value.length >= 2 && value.length % 2 == 0 && value.all { it in '0'..'9' || it in 'A'..'F' }

    private const val HEX_CHARS = "0123456789ABCDEF"
}
