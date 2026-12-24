package com.nrlptt.pttapp.platform.push

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Notification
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
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.model.CompanionSnapshot
import com.nrlptt.pttapp.widget.SnapshotStore

class PttSessionService : Service() {
    private var audioManager: AudioManager? = null
    private var focusRequest: android.media.AudioFocusRequest? = null
    private var hasFocus = false
    private var isForeground = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var keepAliveRequested = true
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
        runCatching {
            ContextCompat.registerReceiver(this, disconnectReceiver, IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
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
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                dispatchSystemPtt(this, false)
                abandonAudioFocus()
                releaseKeepAliveLocks()
                runCatching { HyteraPdcController.getInstance(this).stop() }
                runCatching { BluetoothPttController.getInstance(this).stop() }
                if (isForeground) {
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    isForeground = false
                }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_TALK -> dispatchSystemPtt(this, true)
            ACTION_PTT_STOP -> dispatchSystemPtt(this, false)
            ACTION_MEDIA_BUTTON -> mediaGate.onKey(intent.getBooleanExtra(EXTRA_KEY_DOWN, false),
                intent.getLongExtra(EXTRA_EVENT_TIME, Long.MIN_VALUE), intent.getIntExtra(EXTRA_REPEAT_COUNT, 0))
        }
        if (intent != null && intent.hasExtra(EXTRA_KEEP_ALIVE)) {
            keepAliveRequested = intent.getBooleanExtra(EXTRA_KEEP_ALIVE, true)
        }
        val snapshot = SnapshotStore(this).load()
        val activeSession = HyteraPdcSnapshotPolicy.shouldResumeOnServiceStart(snapshot)
        if (!activeSession && (intent == null || intent.action == ACTION_REFRESH)) {
            if (!isForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                showNotification(snapshot, syncHytera = false)
            }
            releaseKeepAliveLocks()
            if (isForeground) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                isForeground = false
            }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!showNotification(snapshot, syncHytera = activeSession)) {
            releaseKeepAliveLocks()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (keepAliveRequested) acquireKeepAliveLocks() else releaseKeepAliveLocks()
        if (intent == null) SessionRestoreBus.requests.tryEmit(null)
        return if (activeSession) START_STICKY else START_NOT_STICKY
    }

    private fun showNotification(snapshot: CompanionSnapshot, syncHytera: Boolean): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            runCatching {
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "NRL 通联", NotificationManager.IMPORTANCE_LOW))
            }
        }
        if (syncHytera) {
            runCatching {
                HyteraPdcController.getInstance(this).apply {
                    start()
                    updateSnapshot(snapshot)
                }
            }
            runCatching {
                BluetoothPttController.getInstance(this).setSessionActive(true)
            }
        }
        val contentIntent = PendingIntent.getActivity(this, 10,
            Intent().setClassName(packageName, "com.nrlptt.pttapp.MainActivity"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun serviceIntent(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(this, PttSessionService::class.java).setAction(action)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(this, requestCode, intent, flags)
            } else {
                PendingIntent.getService(this, requestCode, intent, flags)
            }
        }
        val color = when (snapshot.network) {
            CompanionNetwork.NRL -> 0xff16856b.toInt()
            CompanionNetwork.DMR -> 0xffd38b26.toInt()
            CompanionNetwork.FMO -> 0xff2688c9.toInt()
        }
        val mediaToken = runCatching { BluetoothPttController.getInstance(this).mediaSessionToken() }.getOrNull()
        val notification = if (mediaToken != null) {
            // Attach platform MediaStyle + MediaSession.Token so Android SystemUI & MediaSessionService
            // officially treat NRL Pulse as the active music player for AVRCP Next/Previous (87/88) keys.
            val platformBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
            platformBuilder
                .setContentTitle(snapshot.title.ifBlank { "NRL 互联" })
                .setContentText(snapshot.subtitle.ifBlank { "正在保持通联连接" })
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setColor(color)
                .setStyle(Notification.MediaStyle().setMediaSession(mediaToken))
            if (!snapshot.isTransmitting) {
                platformBuilder.addAction(
                    Notification.Action.Builder(android.R.drawable.ic_btn_speak_now, "Talk", serviceIntent(ACTION_TALK, 11)).build(),
                )
            }
            platformBuilder.addAction(
                Notification.Action.Builder(android.R.drawable.ic_media_pause, "End", serviceIntent(ACTION_PTT_STOP, 12)).build(),
            )
            platformBuilder.build()
        } else {
            val builder = NotificationCompat.Builder(this, CHANNEL_ID).setContentTitle(snapshot.title.ifBlank { "NRL 互联" })
                .setContentText(snapshot.subtitle.ifBlank { "正在保持通联连接" }).setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(contentIntent).setOngoing(true).setColor(color)
            if (!snapshot.isTransmitting) builder.addAction(0, "Talk", serviceIntent(ACTION_TALK, 11))
            builder.addAction(0, "End", serviceIntent(ACTION_PTT_STOP, 12))
            builder.build()
        }
        return if (Build.VERSION.SDK_INT >= 34) {
            val microphone = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val bluetooth = ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            val type = when {
                microphone && bluetooth ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                microphone ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                else ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            val started = runCatching {
                startForeground(NOTIFICATION_ID, notification, type)
                true
            }.getOrElse {
                runCatching {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    true
                }.getOrDefault(false)
            }
            if (started) isForeground = true
            started
        } else {
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                isForeground = true
                true
            }.getOrDefault(false)
        }
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        if (hasFocus) return
        hasFocus = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioManagerCompat.focusRequest(focusListener)
                focusRequest = request
                manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                    AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(false)
    }

    private fun abandonAudioFocus() {
        val manager = audioManager
        if (manager != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest?.let(manager::abandonAudioFocusRequest)
                } else if (hasFocus) {
                    @Suppress("DEPRECATION")
                    manager.abandonAudioFocus(focusListener)
                }
            }
        }
        focusRequest = null
        hasFocus = false
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireKeepAliveLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nrlptt:ptt-session")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire()
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "nrlptt:wifi-session")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseKeepAliveLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    override fun onDestroy() {
        mediaGate.cancel()
        abandonAudioFocus()
        releaseKeepAliveLocks()
        if (isForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isForeground = false
        }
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
        const val EXTRA_KEEP_ALIVE = "keepAlive"
    }
}

@TargetApi(Build.VERSION_CODES.O)
private object AudioManagerCompat {
    fun focusRequest(listener: AudioManager.OnAudioFocusChangeListener): android.media.AudioFocusRequest =
        android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setOnAudioFocusChangeListener(listener)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setWillPauseWhenDucked(false)
            .build()
}
