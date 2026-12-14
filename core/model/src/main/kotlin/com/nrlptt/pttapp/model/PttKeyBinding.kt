package com.nrlptt.pttapp.model

data class PttKeyBinding(
    val keyCode: Int? = null,
    val downAction: String? = null,
    val upAction: String? = null,
) {
    fun matchesKey(value: Int): Boolean = keyCode == value

    fun matchesBroadcast(action: String, isDown: Boolean): Boolean = when {
        isDown && downAction == action -> true
        !isDown && upAction == action -> true
        downAction == action && upAction == null -> true
        else -> false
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
            "com.hytera.ptt.DOWN", "com.hytera.ptt.key.down", "com.hytera.ptt.key.DOWN", "com.hytera.android.ptt.DOWN" -> true
            "PTT_UP", "android.intent.action.PTT_UP",
            "com.hytera.ptt.UP", "com.hytera.ptt.key.up", "com.hytera.ptt.key.UP", "com.hytera.android.ptt.UP" -> false
            else -> null
        }
    }
}
