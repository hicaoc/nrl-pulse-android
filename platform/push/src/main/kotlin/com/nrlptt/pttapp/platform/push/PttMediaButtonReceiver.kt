package com.nrlptt.pttapp.platform.push

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.PttBroadcastDecoder
import com.nrlptt.pttapp.model.PttKeyBinding
import com.nrlptt.pttapp.model.ShortcutTrigger
import com.nrlptt.pttapp.model.WidgetActionValidator
import com.nrlptt.pttapp.widget.CompanionActionReceiver
import com.nrlptt.pttapp.widget.SnapshotStore
import kotlinx.coroutines.flow.MutableSharedFlow

object SystemPttBus {
    val actions = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    val subscriptionCount = actions.subscriptionCount
}

object SystemChannelBus {
    val steps = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val subscriptionCount = steps.subscriptionCount
}

object SessionRestoreBus {
    val requests = MutableSharedFlow<Boolean?>(extraBufferCapacity = 2)
}

class PttBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (SnapshotStore(context).load().connection.name != "CONNECTED") return
        SessionRestoreBus.requests.tryEmit(null)
        runCatching { ContextCompat.startForegroundService(context, Intent(context, PttSessionService::class.java).setAction(PttSessionService.ACTION_REFRESH)) }
    }
}

class PttMediaButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action.orEmpty()
        if (action == Intent.ACTION_BOOT_COMPLETED) return
        val store = PttKeyBindingStore(context)
        val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
        if (action == Intent.ACTION_MEDIA_BUTTON && event != null) {
            BluetoothPttDiagLog.record("MBR", "MEDIA_BUTTON code=${event.keyCode} act=${event.action} rep=${event.repeatCount}")
            if (BluetoothPttController.getInstance(context).handleMediaKeyEvent(event)) {
                if (isOrderedBroadcast) runCatching { abortBroadcast() }
                return
            }
        }
        if (store.isLearning() && action != Intent.ACTION_MEDIA_BUTTON) {
            store.save(PttKeyBinding.forBroadcast(action, event?.keyCode))
            PttKeyBindingBus.bindings.tryEmit(store.load())
            if (isOrderedBroadcast) runCatching { abortBroadcast() }
            return
        }
        val shortcutStore = ShortcutKeyStore(context)
        if (shortcutStore.learningAction() != null && action != Intent.ACTION_MEDIA_BUTTON && action.isNotBlank()) {
            val isExplicitRelease = (intent.hasExtra("pressed") && !intent.getBooleanExtra("pressed", true)) ||
                (intent.hasExtra("isPressed") && !intent.getBooleanExtra("isPressed", true)) ||
                (intent.hasExtra("state") && !intent.getBooleanExtra("state", true))
            if (!isExplicitRelease && SystemShortcutBus.subscriptionCount.value > 0) {
                SystemShortcutBus.triggers.tryEmit(ShortcutTrigger.forBroadcast(action))
            }
            if (isOrderedBroadcast) runCatching { abortBroadcast() }
            return
        }
        val binding = store.load()
        val state = when {
            binding.matchesBroadcast(action, true) -> true
            binding.matchesBroadcast(action, false) -> false
            else -> PttBroadcastDecoder.isDownAction(action, intent.getBooleanExtra("pressed", intent.getBooleanExtra("isPressed", intent.getBooleanExtra("state", false))))
        }
        if (state != null) {
            startPttService(context, state, event)
            if (isOrderedBroadcast) runCatching { abortBroadcast() }
            return
        }
        if (action != Intent.ACTION_MEDIA_BUTTON && shortcutStore.load().actionForBroadcast(action) != null) {
            val isExplicitRelease = (intent.hasExtra("pressed") && !intent.getBooleanExtra("pressed", true)) ||
                (intent.hasExtra("isPressed") && !intent.getBooleanExtra("isPressed", true)) ||
                (intent.hasExtra("state") && !intent.getBooleanExtra("state", true))
            if (!isExplicitRelease && SystemShortcutBus.subscriptionCount.value > 0) {
                SystemShortcutBus.triggers.tryEmit(ShortcutTrigger.forBroadcast(action))
            }
            if (isOrderedBroadcast) runCatching { abortBroadcast() }
            return
        }
        if (action != Intent.ACTION_MEDIA_BUTTON || event == null) return
        if (event.keyCode != KeyEvent.KEYCODE_HEADSETHOOK &&
            event.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE &&
            event.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY &&
            event.keyCode != KeyEvent.KEYCODE_MEDIA_PAUSE &&
            event.keyCode != KeyEvent.KEYCODE_MEDIA_NEXT &&
            event.keyCode != KeyEvent.KEYCODE_MEDIA_PREVIOUS &&
            event.keyCode != PttKeyBinding.HYTERA_P60_KEY_CODE &&
            !binding.matchesKey(event.keyCode)
        ) return
        val down = when {
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY && event.action == KeyEvent.ACTION_DOWN -> true
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE && event.action == KeyEvent.ACTION_DOWN -> false
            event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT && event.action == KeyEvent.ACTION_DOWN -> true
            event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS && event.action == KeyEvent.ACTION_DOWN -> false
            event.action == KeyEvent.ACTION_DOWN -> true
            event.action == KeyEvent.ACTION_UP -> false
            else -> return
        }
        startPttService(context, down, event)
        if (isOrderedBroadcast) runCatching { abortBroadcast() }
    }

    private fun startPttService(context: Context, down: Boolean, event: KeyEvent?) {
        val service = Intent(context, PttSessionService::class.java).setAction(PttSessionService.ACTION_MEDIA_BUTTON)
            .putExtra(PttSessionService.EXTRA_KEY_DOWN, down).putExtra(PttSessionService.EXTRA_EVENT_TIME, event?.eventTime ?: 0L)
            .putExtra(PttSessionService.EXTRA_REPEAT_COUNT, event?.repeatCount ?: 0)
        runCatching { ContextCompat.startForegroundService(context, service) }
    }
}

internal fun dispatchSystemPtt(context: Context, start: Boolean) {
    val snapshot = SnapshotStore(context).load()
    val action = if (start) CompanionAction.Talk else CompanionAction.Stop
    if (start) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!WidgetActionValidator.validate(snapshot, action, snapshot.actionToken, snapshot.generation, System.currentTimeMillis())) return
    }
    if (SystemPttBus.subscriptionCount.value > 0) {
        SystemPttBus.actions.tryEmit(start)
    } else if (start) {
        SessionRestoreBus.requests.tryEmit(true)
    }
}
