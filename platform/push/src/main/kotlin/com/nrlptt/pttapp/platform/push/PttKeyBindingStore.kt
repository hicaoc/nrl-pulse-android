package com.nrlptt.pttapp.platform.push

import android.content.Context
import com.nrlptt.pttapp.model.PttKeyBinding
import kotlinx.coroutines.flow.MutableSharedFlow

class PttKeyBindingStore(context: Context) {
    private val preferences = context.getSharedPreferences("ptt_key_binding", Context.MODE_PRIVATE)

    fun load(): PttKeyBinding = PttKeyBinding(
        keyCode = preferences.getInt("keyCode", 0).takeIf { it > 0 },
        downAction = preferences.getString("downAction", null),
        upAction = preferences.getString("upAction", null),
    )

    fun save(binding: PttKeyBinding) {
        preferences.edit().putInt("keyCode", binding.keyCode ?: 0)
            .putString("downAction", binding.downAction).putString("upAction", binding.upAction)
            .putBoolean("learning", false).commit()
    }

    fun clearBinding() {
        preferences.edit().remove("keyCode").remove("downAction").remove("upAction").putBoolean("learning", false).commit()
    }

    fun setLearning(enabled: Boolean) { preferences.edit().putBoolean("learning", enabled).commit() }
    fun isLearning(): Boolean = preferences.getBoolean("learning", false)
    fun setSoftwarePttEnabled(enabled: Boolean) { preferences.edit().putBoolean("softwareEnabled", enabled).commit() }
    fun isSoftwarePttEnabled(): Boolean = preferences.getBoolean("softwareEnabled", true)
}

object PttKeyBindingBus {
    val bindings = MutableSharedFlow<PttKeyBinding>(extraBufferCapacity = 2)
}
