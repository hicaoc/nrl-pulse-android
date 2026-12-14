package com.nrlptt.pttapp.platform.push

import android.annotation.TargetApi
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.widget.SnapshotStore

class PttSessionService : Service() {
    private lateinit var audioManager: AudioManager
    private var focusRequest: android.media.AudioFocusRequest? = null
    private var hasFocus = false
    private var telephony: TelephonyManager? = null
    private var phoneListener: PhoneStateListener? = null
    private val incomingCalls = IncomingCallController(onStop = { dispatchSystemPtt(this, false) })
    private val mediaGate = MediaButtonPttGate(
        onStart = { dispatchSystemPtt(this, true); requestAudioFocus() },
        onStop = { dispatchSystemPtt(this, false); abandonAudioFocus() },
    )
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> incomingCalls.onAudioFocus(FocusChange.LOSS)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                incomingCalls.onAudioFocus(FocusChange.LOSS_TRANSIENT)
            AudioManager.AUDIOFOCUS_GAIN -> incomingCalls.onAudioFocus(FocusChange.GAIN)
        }
    }
    private val disconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) dispatchSystemPtt(context, false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        HyteraPdcController.getInstance(this).start()
        ContextCompat.registerReceiver(this, disconnectReceiver, IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            telephony = getSystemService(TelephonyManager::class.java)
            phoneListener = object : PhoneStateListener() {
                @Deprecated("Required on API 26–30")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    incomingCalls.onCallState(when (state) {
                        TelephonyManager.CALL_STATE_RINGING -> CallState.RINGING
                        TelephonyManager.CALL_STATE_OFFHOOK -> CallState.OFFHOOK
                        else -> CallState.IDLE
                    })
                }
            }
            @Suppress("DEPRECATION") telephony?.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                dispatchSystemPtt(this, false)
                abandonAudioFocus()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_TALK -> dispatchSystemPtt(this, true)
            ACTION_PTT_STOP -> dispatchSystemPtt(this, false)
            ACTION_MEDIA_BUTTON -> mediaGate.onKey(intent.getBooleanExtra(EXTRA_KEY_DOWN, false),
                intent.getLongExtra(EXTRA_EVENT_TIME, Long.MIN_VALUE), intent.getIntExtra(EXTRA_REPEAT_COUNT, 0))
        }
        showNotification()
        if (intent == null) SessionRestoreBus.requests.tryEmit(null)
        return if (SnapshotStore(this).load().connection.name == "CONNECTED") START_STICKY else START_NOT_STICKY
    }

    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "NRL 通联", NotificationManager.IMPORTANCE_LOW))
        }
        val snapshot = SnapshotStore(this).load()
        HyteraPdcController.getInstance(this).updateSnapshot(snapshot)
        val contentIntent = PendingIntent.getActivity(this, 10,
            Intent().setClassName(packageName, "com.nrlptt.pttapp.MainActivity"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun serviceIntent(action: String, requestCode: Int) = PendingIntent.getService(this, requestCode,
            Intent(this, PttSessionService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID).setContentTitle(snapshot.title.ifBlank { "NRL 互联" })
            .setContentText(snapshot.subtitle.ifBlank { "正在保持通联连接" }).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(contentIntent).setOngoing(true).setColor(when (snapshot.network) {
                CompanionNetwork.NRL -> 0xff16856b.toInt()
                CompanionNetwork.DMR -> 0xffd38b26.toInt()
                CompanionNetwork.FMO -> 0xff2688c9.toInt()
            })
        if (!snapshot.isTransmitting) builder.addAction(0, "Talk", serviceIntent(ACTION_TALK, 11))
        builder.addAction(0, "End", serviceIntent(ACTION_PTT_STOP, 12))
        val notification = builder.build()
        if (Build.VERSION.SDK_INT >= 34) {
            val microphone = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val bluetooth = ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            val type = when {
                snapshot.isTransmitting && microphone && bluetooth ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                snapshot.isTransmitting && microphone ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun requestAudioFocus() {
        if (hasFocus) return
        hasFocus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioManagerCompat.focusRequest(focusListener)
            focusRequest = request
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let(audioManager::abandonAudioFocusRequest)
        } else if (hasFocus) {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
        focusRequest = null
        hasFocus = false
    }

    override fun onDestroy() {
        mediaGate.cancel()
        abandonAudioFocus()
        @Suppress("DEPRECATION") phoneListener?.let { telephony?.listen(it, PhoneStateListener.LISTEN_NONE) }
        runCatching { unregisterReceiver(disconnectReceiver) }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "ptt-session"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.nrlptt.pttapp.session.STOP"
        const val ACTION_TALK = "com.nrlptt.pttapp.session.TALK"
        const val ACTION_PTT_STOP = "com.nrlptt.pttapp.session.PTT_STOP"
        const val ACTION_REFRESH = "com.nrlptt.pttapp.session.REFRESH"
        const val ACTION_MEDIA_BUTTON = "com.nrlptt.pttapp.session.MEDIA_BUTTON"
        const val EXTRA_KEY_DOWN = "keyDown"
        const val EXTRA_EVENT_TIME = "eventTime"
        const val EXTRA_REPEAT_COUNT = "repeatCount"
    }
}

@TargetApi(Build.VERSION_CODES.O)
private object AudioManagerCompat {
    fun focusRequest(listener: AudioManager.OnAudioFocusChangeListener): android.media.AudioFocusRequest =
        android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener(listener)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setWillPauseWhenDucked(true).build()
}
