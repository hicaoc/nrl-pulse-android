package com.nrlptt.pttapp.wear

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import com.nrlptt.pttapp.model.WearProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.util.concurrent.Executors

object WearStatusStore {
    val title = MutableStateFlow("NRL")
    val subtitle = MutableStateFlow("")
    val transmitting = MutableStateFlow(false)
}

class WearMainActivity : Activity() {
    private val statusExecutor = Executors.newSingleThreadExecutor()
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var transmitting = false
    private lateinit var status: TextView
    private lateinit var button: Button
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = TextView(this).apply { textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        status = TextView(this).apply { textSize = 14f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER }
        button = Button(this).apply {
            text = getString(R.string.wear_ptt)
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
                    return@setOnClickListener
                }
                togglePtt()
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(20, 25, 30))
            addView(title); addView(status); addView(button)
        })
        statusExecutor.execute {
            while (!statusExecutor.isShutdown) {
                runOnUiThread {
                    title.text = WearStatusStore.title.value
                    status.text = WearStatusStore.subtitle.value.ifBlank { getString(R.string.wear_disconnected) }
                    button.text = getString(if (WearStatusStore.transmitting.value) R.string.wear_end else R.string.wear_ptt)
                }
                Thread.sleep(250)
            }
        }
    }
    private fun togglePtt() {
        transmitting = !transmitting
        WearStatusStore.transmitting.value = transmitting
        ioExecutor.execute {
            val nodes = Tasks.await(Wearable.getNodeClient(this).connectedNodes)
            nodes.forEach { node -> Tasks.await(Wearable.getMessageClient(this).sendMessage(node.id, if (transmitting) WearProtocol.START else WearProtocol.STOP, ByteArray(0))) }
        }
    }
    override fun onDestroy() {
        if (transmitting) togglePtt()
        statusExecutor.shutdown()
        ioExecutor.shutdown()
        super.onDestroy()
    }
}

class WearListenerService : com.google.android.gms.wearable.WearableListenerService() {
    private var audio: WearAudioSession? = null
    override fun onMessageReceived(event: com.google.android.gms.wearable.MessageEvent) {
        when (event.path) {
            WearProtocol.SNAPSHOT -> {
                val json = JSONObject(String(event.data))
                WearStatusStore.title.value = json.optString("title")
                WearStatusStore.subtitle.value = json.optString("subtitle")
                WearStatusStore.transmitting.value = json.optBoolean("tx")
            }
            WearProtocol.STOP -> { audio?.close(); audio = null }
        }
    }
    override fun onChannelOpened(channel: com.google.android.gms.wearable.ChannelClient.Channel) {
        audio?.close()
        audio = WearAudioSession(this, channel).also { it.start() }
    }
    override fun onChannelClosed(channel: com.google.android.gms.wearable.ChannelClient.Channel, closeReason: Int, errorCode: Int) {
        audio?.close(); audio = null
        WearStatusStore.transmitting.value = false
    }
    override fun onDestroy() { audio?.close(); super.onDestroy() }
}
