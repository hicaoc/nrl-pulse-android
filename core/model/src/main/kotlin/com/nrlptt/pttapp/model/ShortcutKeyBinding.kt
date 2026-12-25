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

enum class ShortcutTriggerType {
    KEY_EVENT,
    BROADCAST,
    HYTERA_TOP_SHORT,
    HYTERA_TOP_LONG,
    HYTERA_EXTRA_TOP_SHORT,
    HYTERA_EXTRA_TOP_LONG,
}

data class ShortcutTrigger(
    val type: ShortcutTriggerType,
    val keyCode: Int? = null,
    val broadcastAction: String? = null,
    val keyLabel: String? = null,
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
                val trigger = when (type) {
                    ShortcutTriggerType.KEY_EVENT -> if (keyCode != null) ShortcutTrigger(type, keyCode = keyCode, keyLabel = label) else null
                    ShortcutTriggerType.BROADCAST -> if (broadcast != null) ShortcutTrigger(type, broadcastAction = broadcast, keyLabel = label) else null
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
