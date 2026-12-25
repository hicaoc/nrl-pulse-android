package com.nrlptt.pttapp.model

enum class ShortcutAction(
    val label: String,
    val description: String,
) {
    CHANNEL_NEXT("下一频道", "NRL 下一房间 / DMR 下一个 TG / FMO 下一个可连接服务器"),
    CHANNEL_PREV("上一频道", "NRL 上一房间 / DMR 上一个 TG / FMO 上一个可连接服务器"),
    REPLAY_LAST_VOICE("重放上一条语音", "一键复听最近收到的通联录音（播放中再按停止）"),
    SWITCH_NETWORK("切换网络模式", "在 NRL / DMR / FMO 之间循环切换"),
    DMR_TOGGLE_SLOT("DMR 切换时隙", "在 TS1 / TS2 之间切换当前发射时隙"),
    AUDIO_CYCLE_ROUTE("切换音频输出", "在扬声器 / 听筒 / 耳机 / 蓝牙间循环切换"),
    TOGGLE_MUTE("静音 / 取消静音", "一键静音或恢复实时守听语音"),
    SEND_BEACON("发送定位信标", "立即发送当前模式的 NRL APRS / FMO 信标"),
    TOGGLE_CONNECTION("连接 / 断开切换", "一键上线或断开当前宽带会话"),
}

enum class ShortcutPressType(val label: String) {
    SHORT("短按"),
    LONG("长按"),
    DOUBLE("双击"),
}

/**
 * Physical programmable keys on Hytera PDC680 / PDC690 verified from Hytera's official
 * `com.dream.api.constant.KeyCode` and `SideKeyManagerImpl_NB`.
 */
enum class HyteraPdcKey(
    val unifiedCode: Int,
    val rawNbCode: Int?,
    val label: String,
    val subtitle: String,
    val supportsDouble: Boolean = true,
) {
    TOP(1002, null, "顶部键 (TK)", "机身顶部橙色键", supportsDouble = false),
    EXTRA_TOP(1019, null, "扩展顶部键", "外接 / 第二顶部键", supportsDouble = false),
    SK1(1003, null, "侧键 SK1", "机身侧边按键 1", supportsDouble = false),
    SK2(1004, 11, "侧键 SK2", "机身侧边按键 2"),
    SK3(1005, 12, "侧键 SK3", "机身侧边按键 3"),
    P1(1007, 224, "可编程键 P1", "PDC680 / PDC690 P1 键"),
    P2(1008, 225, "可编程键 P2", "PDC680 / PDC690 P2 键"),
    P3(1009, 226, "可编程键 P3", "PDC680 / PDC690 P3 键"),
    FRONT_P1(1017, 2, "前面板 P1 键", "PDC680 前面板左功能键"),
    FRONT_P2(1018, 3, "前面板 P2 键", "PDC680 前面板右功能键"),
    VOICE_UP(1010, 22, "侧边音量+ / 蓝环上键", "音量加 / 蓝牙配件上键"),
    VOICE_DOWN(1011, 23, "侧边音量- / 蓝环下键", "音量减 / 蓝牙配件下键");

    fun triggerFor(pressType: ShortcutPressType): ShortcutTrigger = when (this) {
        TOP -> if (pressType == ShortcutPressType.LONG) ShortcutTrigger.hyteraTopLong() else ShortcutTrigger.hyteraTopShort()
        EXTRA_TOP -> if (pressType == ShortcutPressType.LONG) ShortcutTrigger.hyteraExtraTopLong() else ShortcutTrigger.hyteraExtraTopShort()
        else -> ShortcutTrigger.forHyteraPdcKey(this, pressType)
    }

    companion object {
        fun fromUnifiedCode(code: Int): HyteraPdcKey? = entries.firstOrNull { it.unifiedCode == code }
        fun fromRawNbCode(rawCode: Int): HyteraPdcKey? = entries.firstOrNull { it.rawNbCode == rawCode }
    }
}

enum class ShortcutTriggerType {
    KEY_EVENT,
    BROADCAST,
    HYTERA_TOP_SHORT,
    HYTERA_TOP_LONG,
    HYTERA_EXTRA_TOP_SHORT,
    HYTERA_EXTRA_TOP_LONG,
    HYTERA_PDC_KEY,
}

data class ShortcutTrigger(
    val type: ShortcutTriggerType,
    val keyCode: Int? = null,
    val broadcastAction: String? = null,
    val keyLabel: String? = null,
    val pressType: ShortcutPressType = ShortcutPressType.SHORT,
) {
    val worksInBackground: Boolean
        get() = type != ShortcutTriggerType.KEY_EVENT

    fun matchesKeyCode(code: Int): Boolean =
        type == ShortcutTriggerType.KEY_EVENT && keyCode != null && keyCode == code

    fun matchesBroadcast(action: String): Boolean =
        type == ShortcutTriggerType.BROADCAST && !broadcastAction.isNullOrBlank() && broadcastAction == action

    fun sameTriggerAs(other: ShortcutTrigger): Boolean = when (type) {
        ShortcutTriggerType.KEY_EVENT -> other.type == ShortcutTriggerType.KEY_EVENT && keyCode == other.keyCode
        ShortcutTriggerType.BROADCAST -> other.type == ShortcutTriggerType.BROADCAST && broadcastAction == other.broadcastAction
        ShortcutTriggerType.HYTERA_PDC_KEY ->
            other.type == ShortcutTriggerType.HYTERA_PDC_KEY &&
                keyCode == other.keyCode &&
                pressType == other.pressType
        else -> other.type == type
    }

    fun conflictsWithPtt(ptt: PttKeyBinding): Boolean = when (type) {
        ShortcutTriggerType.KEY_EVENT -> keyCode != null && ptt.matchesKey(keyCode)
        ShortcutTriggerType.BROADCAST -> !broadcastAction.isNullOrBlank() &&
            (ptt.downAction == broadcastAction || ptt.upAction == broadcastAction)
        else -> false
    }

    fun displaySummary(): String = when (type) {
        ShortcutTriggerType.KEY_EVENT -> {
            val code = keyCode ?: 0
            val label = keyLabel?.trim()?.takeIf { it.isNotEmpty() && it != code.toString() }
            if (label != null) "按键 $label ($code)" else "按键 $code"
        }
        ShortcutTriggerType.BROADCAST -> "广播 ${broadcastAction.orEmpty()}"
        ShortcutTriggerType.HYTERA_TOP_SHORT -> "PDC 顶部键（短按）"
        ShortcutTriggerType.HYTERA_TOP_LONG -> "PDC 顶部键（长按）"
        ShortcutTriggerType.HYTERA_EXTRA_TOP_SHORT -> "PDC 扩展顶部键（短按）"
        ShortcutTriggerType.HYTERA_EXTRA_TOP_LONG -> "PDC 扩展顶部键（长按）"
        ShortcutTriggerType.HYTERA_PDC_KEY -> {
            val pdcKey = keyCode?.let(HyteraPdcKey::fromUnifiedCode)
            val name = pdcKey?.label ?: keyLabel?.takeIf { it.isNotBlank() } ?: "按键 ${keyCode ?: 0}"
            "PDC $name（${pressType.label}）"
        }
    }

    companion object {
        fun forKeyCode(keyCode: Int, keyLabel: String? = null): ShortcutTrigger =
            ShortcutTrigger(
                type = ShortcutTriggerType.KEY_EVENT,
                keyCode = keyCode,
                keyLabel = keyLabel?.trim()?.takeIf { it.isNotEmpty() },
            )

        fun fromManualKeyCode(raw: String): ShortcutTrigger? =
            raw.trim().toIntOrNull()?.takeIf { it in 1..65535 }?.let { forKeyCode(it) }

        fun forBroadcast(action: String): ShortcutTrigger =
            ShortcutTrigger(
                type = ShortcutTriggerType.BROADCAST,
                broadcastAction = action.trim(),
            )

        fun hyteraTopShort(): ShortcutTrigger = ShortcutTrigger(ShortcutTriggerType.HYTERA_TOP_SHORT)
        fun hyteraTopLong(): ShortcutTrigger = ShortcutTrigger(ShortcutTriggerType.HYTERA_TOP_LONG)
        fun hyteraExtraTopShort(): ShortcutTrigger = ShortcutTrigger(ShortcutTriggerType.HYTERA_EXTRA_TOP_SHORT)
        fun hyteraExtraTopLong(): ShortcutTrigger = ShortcutTrigger(ShortcutTriggerType.HYTERA_EXTRA_TOP_LONG)

        fun forHyteraPdcKey(key: HyteraPdcKey, pressType: ShortcutPressType = ShortcutPressType.SHORT): ShortcutTrigger =
            when (key) {
                HyteraPdcKey.TOP -> if (pressType == ShortcutPressType.LONG) hyteraTopLong() else hyteraTopShort()
                HyteraPdcKey.EXTRA_TOP -> if (pressType == ShortcutPressType.LONG) hyteraExtraTopLong() else hyteraExtraTopShort()
                else -> ShortcutTrigger(
                    type = ShortcutTriggerType.HYTERA_PDC_KEY,
                    keyCode = key.unifiedCode,
                    keyLabel = key.label,
                    pressType = pressType,
                )
            }
    }
}

data class ShortcutKeyMap(
    val bindings: Map<ShortcutAction, ShortcutTrigger> = emptyMap(),
) {
    val isEmpty: Boolean get() = bindings.isEmpty()

    operator fun get(action: ShortcutAction): ShortcutTrigger? = bindings[action]

    fun withBinding(action: ShortcutAction, trigger: ShortcutTrigger): ShortcutKeyMap {
        val cleaned = bindings.filterValues { existing -> !existing.sameTriggerAs(trigger) }
        return ShortcutKeyMap(cleaned + (action to trigger))
    }

    fun withoutBinding(action: ShortcutAction): ShortcutKeyMap =
        if (action in bindings) ShortcutKeyMap(bindings - action) else this

    fun actionForKeyCode(keyCode: Int): ShortcutAction? =
        bindings.entries.firstOrNull { (_, trigger) -> trigger.matchesKeyCode(keyCode) }?.key

    fun actionForBroadcast(broadcastAction: String): ShortcutAction? =
        bindings.entries.firstOrNull { (_, trigger) -> trigger.matchesBroadcast(broadcastAction) }?.key

    fun actionForTrigger(trigger: ShortcutTrigger): ShortcutAction? =
        bindings.entries.firstOrNull { (_, bound) -> bound.sameTriggerAs(trigger) }?.key

    fun serialize(): String = bindings.entries.joinToString("\n") { (action, trigger) ->
        listOf(
            action.name,
            trigger.type.name,
            trigger.keyCode?.toString().orEmpty(),
            escapeField(trigger.broadcastAction.orEmpty()),
            escapeField(trigger.keyLabel.orEmpty()),
            trigger.pressType.name,
        ).joinToString("\t")
    }

    companion object {
        fun deserialize(raw: String?): ShortcutKeyMap {
            if (raw.isNullOrBlank()) return ShortcutKeyMap()
            val map = LinkedHashMap<ShortcutAction, ShortcutTrigger>()
            raw.lineSequence().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.split('\t')
                if (parts.size < 2) return@forEach
                val action = runCatching { ShortcutAction.valueOf(parts[0]) }.getOrNull() ?: return@forEach
                val type = runCatching { ShortcutTriggerType.valueOf(parts[1]) }.getOrNull() ?: return@forEach
                val keyCode = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 }
                val broadcast = parts.getOrNull(3)?.let(::unescapeField)?.takeIf { it.isNotEmpty() }
                val label = parts.getOrNull(4)?.let(::unescapeField)?.takeIf { it.isNotEmpty() }
                val pressType = parts.getOrNull(5)
                    ?.let { name -> runCatching { ShortcutPressType.valueOf(name) }.getOrNull() }
                    ?: ShortcutPressType.SHORT
                val trigger = when (type) {
                    ShortcutTriggerType.KEY_EVENT -> if (keyCode != null) ShortcutTrigger(type, keyCode = keyCode, keyLabel = label) else null
                    ShortcutTriggerType.BROADCAST -> if (broadcast != null) ShortcutTrigger(type, broadcastAction = broadcast, keyLabel = label) else null
                    ShortcutTriggerType.HYTERA_PDC_KEY -> if (keyCode != null) {
                        ShortcutTrigger(
                            type = type,
                            keyCode = keyCode,
                            keyLabel = HyteraPdcKey.fromUnifiedCode(keyCode)?.label ?: label,
                            pressType = pressType,
                        )
                    } else null
                    ShortcutTriggerType.HYTERA_TOP_SHORT,
                    ShortcutTriggerType.HYTERA_TOP_LONG,
                    ShortcutTriggerType.HYTERA_EXTRA_TOP_SHORT,
                    ShortcutTriggerType.HYTERA_EXTRA_TOP_LONG,
                    -> ShortcutTrigger(type)
                } ?: return@forEach
                map[action] = trigger
            }
            return ShortcutKeyMap(map)
        }

        private fun escapeField(value: String): String =
            value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

        private fun unescapeField(value: String): String {
            if ('\\' !in value) return value
            val out = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c == '\\' && i + 1 < value.length) {
                    when (value[i + 1]) {
                        '\\' -> out.append('\\')
                        't' -> out.append('\t')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        else -> out.append(value[i + 1])
                    }
                    i += 2
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
    }
}

/**
 * Decodes Hytera PDC680 / PDC690 `IPocCallSrvListener.onTopButton(int operation)` and
 * `onExtraTopButton(int operation, int key)` callbacks.
 *
 * Operation codes verified from `com.dream.call` (`DrmCallClientListenerStub`):
 * - `0` = SHORT_CLICK
 * - `1` = DOWN
 * - `2` = LONG_CLICK
 * - `3` = UP
 */
object HyteraTopButtonDecoder {
    const val OP_SHORT_CLICK = 0
    const val OP_DOWN = 1
    const val OP_LONG_CLICK = 2
    const val OP_UP = 3

    fun decodeTopButton(operation: Int): ShortcutTrigger? = when (operation) {
        OP_SHORT_CLICK -> ShortcutTrigger.hyteraTopShort()
        OP_LONG_CLICK -> ShortcutTrigger.hyteraTopLong()
        else -> null
    }

    fun decodeExtraTopButton(operation: Int, @Suppress("UNUSED_PARAMETER") keyCode: Int = 0): ShortcutTrigger? = when (operation) {
        OP_SHORT_CLICK -> ShortcutTrigger.hyteraExtraTopShort()
        OP_LONG_CLICK -> ShortcutTrigger.hyteraExtraTopLong()
        else -> null
    }
}

/**
 * Decodes Hytera PDC680 / PDC690 programmable physical key broadcasts verified from Hytera's
 * `SideKeyManagerImpl_NB` and `SideKeyManagerImpl_Default`:
 * - `com.dream.thirdpartyDefine`: extras `key` (2, 3, 11, 12, 22, 23, 224, 225, 226) and
 *   `operation` (0 = short press, 2 = long press, 5 = double click).
 * - `com.dream.side.key.action`: extras `keyCode` (unified 1003..1018 or raw NB codes) and
 *   `operator` (2 = short press, 4 = long press, 3 = double click).
 */
object HyteraPdcSideKeyDecoder {
    const val ACTION_THIRDPARTY_DEFINE = "com.dream.thirdpartyDefine"
    const val ACTION_SIDE_KEY = "com.dream.side.key.action"
    const val ACTION_SK1_DOWN = "com.dream.sk1_down"
    const val ACTION_SK1_UP = "com.dream.sk1_up"

    // Keys handled exclusively by com.dream.call (PTT / channel knob / top keys) — never re-emit
    // from thirdpartyDefine or dsp_service to avoid double-triggering.
    private val CALL_MANAGER_CONTROL_KEYS = setOf(16, 17, 90, 91, 92, 93, 94, 125)

    fun decodeThirdPartyDefine(rawKey: Int, rawOperation: Int): ShortcutTrigger? {
        if (rawKey <= 0 || rawKey in CALL_MANAGER_CONTROL_KEYS) return null
        val pressType = when (rawOperation) {
            0 -> ShortcutPressType.SHORT
            2 -> ShortcutPressType.LONG
            5 -> ShortcutPressType.DOUBLE
            else -> return null
        }
        val key = HyteraPdcKey.fromRawNbCode(rawKey) ?: HyteraPdcKey.fromUnifiedCode(rawKey)
        return if (key != null) {
            ShortcutTrigger.forHyteraPdcKey(key, pressType)
        } else {
            ShortcutTrigger(
                type = ShortcutTriggerType.HYTERA_PDC_KEY,
                keyCode = rawKey,
                keyLabel = "键 $rawKey",
                pressType = pressType,
            )
        }
    }

    fun decodeSideKeyAction(keyCode: Int, operator: Int): ShortcutTrigger? {
        if (keyCode <= 0 || keyCode in CALL_MANAGER_CONTROL_KEYS || keyCode == 1001) return null
        val pressType = when (operator) {
            2 -> ShortcutPressType.SHORT
            4 -> ShortcutPressType.LONG
            3 -> ShortcutPressType.DOUBLE
            else -> return null
        }
        val key = HyteraPdcKey.fromUnifiedCode(keyCode) ?: HyteraPdcKey.fromRawNbCode(keyCode)
        return if (key != null) {
            ShortcutTrigger.forHyteraPdcKey(key, pressType)
        } else {
            ShortcutTrigger(
                type = ShortcutTriggerType.HYTERA_PDC_KEY,
                keyCode = keyCode,
                keyLabel = "键 $keyCode",
                pressType = pressType,
            )
        }
    }
}
