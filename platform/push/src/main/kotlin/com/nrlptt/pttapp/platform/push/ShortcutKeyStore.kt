package com.nrlptt.pttapp.platform.push

import android.content.Context
import com.nrlptt.pttapp.model.ShortcutAction
import com.nrlptt.pttapp.model.ShortcutKeyMap
import com.nrlptt.pttapp.model.ShortcutTrigger
import kotlinx.coroutines.flow.MutableSharedFlow

class ShortcutKeyStore(context: Context) {
    private val preferences = context.getSharedPreferences("shortcut_key_bindings", Context.MODE_PRIVATE)

    fun load(): ShortcutKeyMap = ShortcutKeyMap.deserialize(preferences.getString(KEY_BINDINGS, null))

    fun save(map: ShortcutKeyMap) {
        preferences.edit()
            .putString(KEY_BINDINGS, map.serialize())
            .remove(KEY_LEARNING_ACTION)
            .commit()
    }

    fun clearAll() {
        preferences.edit()
            .remove(KEY_BINDINGS)
            .remove(KEY_LEARNING_ACTION)
            .commit()
    }

    fun setLearningAction(action: ShortcutAction?) {
        preferences.edit().apply {
            if (action == null) remove(KEY_LEARNING_ACTION) else putString(KEY_LEARNING_ACTION, action.name)
        }.commit()
    }

    fun learningAction(): ShortcutAction? = preferences.getString(KEY_LEARNING_ACTION, null)
        ?.let { name -> runCatching { ShortcutAction.valueOf(name) }.getOrNull() }

    companion object {
        private const val KEY_BINDINGS = "bindings_v1"
        private const val KEY_LEARNING_ACTION = "learning_action"
    }
}

object SystemShortcutBus {
    val triggers = MutableSharedFlow<ShortcutTrigger>(extraBufferCapacity = 16)
    val subscriptionCount = triggers.subscriptionCount
}
