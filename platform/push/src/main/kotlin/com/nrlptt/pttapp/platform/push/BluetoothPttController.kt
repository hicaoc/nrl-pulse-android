package com.nrlptt.pttapp.platform.push

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.model.BluetoothPttProtocol
import com.nrlptt.pttapp.model.BluetoothPttTransport
import com.nrlptt.pttapp.model.PttKeyBinding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class DiscoveredBleDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val likelyPtt: Boolean,
)

data class BluetoothPttStatus(
    val learning: Boolean = false,
    val ignoreMediaKeys: Boolean = false,
    val mediaSessionActive: Boolean = false,
    val bleScanning: Boolean = false,
    val discoveredBleDevices: List<DiscoveredBleDevice> = emptyList(),
    val connectedSppDevices: List<String> = emptyList(),
    val connectedBleDevices: List<String> = emptyList(),
    val probeSummary: String = "",
    val lastEventSummary: String = "",
    val missingBluetoothPermission: Boolean = false,
)

/**
 * Multi-protocol Bluetooth speaker-microphone & PTT button controller:
 * 1. MediaSession (`ACTION_MEDIA_BUTTON`) for AVRCP / HID media-key headsets & RSMs (foreground + background).
 * 2. HFP Vendor-Specific AT commands (`BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT`).
 * 3. Classic Bluetooth SPP / RFCOMM serial stream (e.g. Hytera SM27W1/SM27W2, Inrico/HYS/B01/B02 RSMs).
 * 4. BLE GATT notifications/indications (e.g. Hytera POA47, SM27W2 BLE, Zello/generic BLE PTT fobs).
 *
 * In learning mode, listens on all 4 channels simultaneously and captures both the press frame and
 * (within a short release-refinement window) the exact release frame.
 */
class BluetoothPttController private constructor(private val appContext: Context) {
    private val store = PttKeyBindingStore(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "bt-ptt-io").apply { isDaemon = true }
    }
    private val _status = MutableStateFlow(BluetoothPttStatus())
    val status: StateFlow<BluetoothPttStatus> = _status.asStateFlow()

    @Volatile private var started = false
    @Volatile private var learning = false
    @Volatile private var ignoreMediaKeysInLearning = false
    @Volatile private var manualBleScanActive = false
    @Volatile private var sessionActive = false
    @Volatile private var appTransmitting = false
    @Volatile private var currentBinding: PttKeyBinding = store.load()

    @Volatile private var mediaSession: MediaSession? = null
    @Volatile private var legacyMediaReceiverRegistered = false
    private var receiverRegistered = false
    private var audioDeviceCallbackRegistered = false
    @Volatile private var bleScanning = false
    private val stopBleScanRunnable = Runnable { stopBleScanInternal() }
    private val mediaRefreshEarlyRunnable = Runnable { refreshMediaSessionInternal(reassertPriority = true) }
    private val mediaRefreshLateRunnable = Runnable { refreshMediaSessionInternal(reassertPriority = true) }
    @Volatile private var lastAudioKickAtMs = 0L
    @Volatile private var lastMediaKeyCode = KeyEvent.KEYCODE_UNKNOWN
    @Volatile private var lastMediaKeyAtMs = 0L
    @Volatile private var lastDispatchedPttDown: Boolean? = null
    @Volatile private var lastDispatchedPttAtMs = 0L
    @Volatile private var lastNativeBtPttAtMs = 0L
    @Volatile private var lastNativeBtPttDown = false
    @Volatile var lastBluetoothMediaPttDownAtMs: Long = 0L
        private set

    private val sppSockets = ConcurrentHashMap<String, BluetoothSocket>()
    private val sppDeviceNames = ConcurrentHashMap<String, String>()
    private val sppConnecting = ConcurrentHashMap.newKeySet<String>()
    private val sppLastAttemptAtMs = ConcurrentHashMap<String, Long>()
    private val gattClients = ConcurrentHashMap<String, BluetoothGatt>()
    private val gattDeviceNames = ConcurrentHashMap<String, String>()
    private val gattSubscribingAtMs = ConcurrentHashMap<String, Long>()
    private val gattDescriptorQueues = ConcurrentHashMap<String, ArrayDeque<Pair<BluetoothGattCharacteristic, ByteArray>>>()
    private val gattPendingVerifyEnable = ConcurrentHashMap.newKeySet<String>()
    private val discoveredBleMap = ConcurrentHashMap<String, DiscoveredBleDevice>()

    private data class PendingReleaseRefinement(
        val binding: PttKeyBinding,
        val expiresAtMs: Long,
    )
    @Volatile private var pendingRefinement: PendingReleaseRefinement? = null

    private val mediaCallback = object : MediaSession.Callback() {
        override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
            val event = extractKeyEvent(mediaButtonIntent) ?: return super.onMediaButtonEvent(mediaButtonIntent)
            BluetoothPttDiagLog.record("MS", "onMediaButtonEvent code=${event.keyCode} act=${event.action} rep=${event.repeatCount}")
            return handleMediaKeyEvent(event)
        }

        override fun onPlay() {
            BluetoothPttDiagLog.record("MS", "onPlay()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_PLAY, fallbackDown = true)
        }

        override fun onPause() {
            BluetoothPttDiagLog.record("MS", "onPause()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_PAUSE, fallbackDown = false)
        }

        override fun onStop() {
            BluetoothPttDiagLog.record("MS", "onStop()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_STOP, fallbackDown = false)
        }

        override fun onSkipToNext() {
            BluetoothPttDiagLog.record("MS", "onSkipToNext()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_NEXT, fallbackDown = true)
        }

        override fun onSkipToPrevious() {
            BluetoothPttDiagLog.record("MS", "onSkipToPrevious()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_PREVIOUS, fallbackDown = false)
        }

        override fun onFastForward() {
            BluetoothPttDiagLog.record("MS", "onFastForward()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, fallbackDown = true)
        }

        override fun onRewind() {
            BluetoothPttDiagLog.record("MS", "onRewind()")
            handleTransportControlFallback(KeyEvent.KEYCODE_MEDIA_REWIND, fallbackDown = false)
        }
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT -> handleHfpVendorIntent(intent)
                BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    val prev = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1)
                    BluetoothPttDiagLog.record("BT", "HFP_AUDIO $prev->$state tx=$appTransmitting")
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                    val device = extractBluetoothDevice(intent)
                    if (state == BluetoothProfile.STATE_CONNECTED && started) {
                        Log.i(TAG, "BT profile connected (${intent.action}) device=${device?.let(::safeDeviceName)}; refreshing MediaSession & bindings")
                        scheduleMediaSessionReconnectRefresh()
                        if (device != null) {
                            handleBluetoothDeviceConnected(device)
                        }
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        lastDispatchedPttDown = null
                        dispatchBluetoothPtt(false)
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    if (started) {
                        scheduleMediaSessionReconnectRefresh()
                        handleBluetoothDeviceConnected(device)
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    val addr = device.address
                    if (currentBinding.btDeviceAddress.equals(addr, ignoreCase = true) ||
                        currentBinding.btTransport == BluetoothPttTransport.MEDIA_BUTTON ||
                        sppSockets.containsKey(addr) || gattClients.containsKey(addr)
                    ) {
                        lastDispatchedPttDown = null
                        dispatchBluetoothPtt(false)
                    }
                    closeSppDevice(addr)
                }
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (!started) return
            val hasBluetooth = addedDevices.any { isBluetoothAudioDevice(it) }
            if (hasBluetooth) {
                Log.i(TAG, "Bluetooth audio device added; scheduling MediaSession refresh")
                scheduleMediaSessionReconnectRefresh()
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val hadBluetooth = removedDevices.any { isBluetoothAudioDevice(it) }
            if (hadBluetooth) {
                lastDispatchedPttDown = null
                dispatchBluetoothPtt(false)
            }
        }
    }

    private fun isBluetoothAudioDevice(info: AudioDeviceInfo): Boolean =
        info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            info.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET || info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))

    private fun handleBluetoothDeviceConnected(device: BluetoothDevice) {
        val binding = currentBinding
        if (binding.btDeviceAddress.equals(device.address, ignoreCase = true)) {
            when (binding.btTransport) {
                BluetoothPttTransport.SPP -> connectSppDevice(device, autoConnectAllowed = true)
                BluetoothPttTransport.BLE_GATT -> connectGattDevice(device, autoConnect = true)
                else -> Unit
            }
        }
        if (learning) {
            probeDeviceForLearning(device)
        } else if (shouldAutoConnectSpp(device)) {
            // Like SmartPTT's MyBluetoothSPPManager: proactively open SPP on connected Classic BT
            // speaker-mics even if the user hasn't explicitly learned SPP yet (or previously learned
            // AVRCP 87/88), so native SPP press/release works reliably during HFP SCO.
            connectSppDevice(device, autoConnectAllowed = true)
        }
    }

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!learning && !manualBleScanActive) return
            val device = result.device ?: return
            val addr = device.address ?: return
            val advName = runCatching { result.scanRecord?.deviceName?.takeIf(String::isNotBlank) }.getOrNull()
            val name = safeDeviceName(device) ?: advName
            val serviceUuids = result.scanRecord?.serviceUuids.orEmpty().map { it.uuid.toString().lowercase(Locale.ROOT) }
            val likely = isLikelyPttBleDevice(name, serviceUuids)
            if (!name.isNullOrBlank() || likely) {
                val entry = DiscoveredBleDevice(
                    address = addr,
                    name = name ?: addr,
                    rssi = result.rssi,
                    likelyPtt = likely,
                )
                discoveredBleMap[addr] = entry
                publishDiscoveredBleDevices()
            }
            if (learning && !gattClients.containsKey(addr) && likely) {
                Log.i(TAG, "Discovered candidate BLE PTT device: $name ($addr)")
                connectGattDevice(device, autoConnect = false)
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        currentBinding = store.load()
        registerBluetoothReceiver()
        registerAudioDeviceCallback()
        updateMediaSessionState()
        reconnectSavedBinding()
        autoConnectConnectedClassicSpp()
    }

    fun stop() {
        started = false
        learning = false
        ignoreMediaKeysInLearning = false
        manualBleScanActive = false
        sessionActive = false
        appTransmitting = false
        pendingRefinement = null
        lastDispatchedPttDown = null
        lastNativeBtPttDown = false
        mainHandler.removeCallbacks(stopBleScanRunnable)
        mainHandler.removeCallbacks(mediaRefreshEarlyRunnable)
        mainHandler.removeCallbacks(mediaRefreshLateRunnable)
        stopBleScanInternal()
        unregisterBluetoothReceiver()
        unregisterAudioDeviceCallback()
        releaseMediaSession()
        closeAllSpp()
        closeAllGatt()
        discoveredBleMap.clear()
        _status.value = BluetoothPttStatus()
    }

    fun setSessionActive(active: Boolean) {
        val wasActive = sessionActive
        sessionActive = active
        if (active && !started) start()
        updateMediaSessionState(reassertPriority = active && !wasActive)
        if (active) {
            reconnectSavedBinding()
            autoConnectConnectedClassicSpp()
        }
    }

    fun setAppTransmitting(transmitting: Boolean) {
        appTransmitting = transmitting
        if (!transmitting) {
            lastDispatchedPttDown = false
        }
        // Keep media-button ownership locked to NRL Pulse during TX:
        // - On Android 7–11 (API <= 30), mirror SmartPTT 9.7.4: pure legacy
        //   registerMediaButtonEventReceiver + brief STREAM_MUSIC playMuteVoice kick (no MediaSession).
        // - On Android 12+ (API >= 31), keep MediaSession in STATE_PLAYING.
        if (started && shouldHoldMediaSession()) {
            mainHandler.post {
                if (useLegacyMediaButtonOnly()) {
                    if (transmitting) {
                        registerLegacyMediaButtonReceiver()
                        playSilentMediaSessionKick(force = true)
                    }
                } else {
                    runCatching {
                        mediaSession?.apply {
                            setPlaybackState(buildPlaybackState(active = true))
                            isActive = true
                        }
                    }
                    if (transmitting) {
                        playSilentMediaSessionKick(force = true)
                    }
                }
            }
        }
    }

    fun mediaSessionToken(): MediaSession.Token? = mediaSession?.sessionToken

    fun isNativePttConnected(): Boolean = sppSockets.isNotEmpty() || gattDeviceNames.isNotEmpty()

    @SuppressLint("MissingPermission")
    fun startBleDeviceScan() {
        if (!started) start()
        if (!hasConnectPermission() || !hasScanPermission()) {
            _status.value = _status.value.copy(missingBluetoothPermission = true)
            return
        }
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        manualBleScanActive = true
        discoveredBleMap.clear()
        publishDiscoveredBleDevices()
        startBleScanInternal(adapter, durationMs = BLE_MANUAL_SCAN_MS)
    }

    fun stopBleDeviceScan() {
        manualBleScanActive = false
        mainHandler.removeCallbacks(stopBleScanRunnable)
        stopBleScanInternal()
    }

    @SuppressLint("MissingPermission")
    fun connectAndBindBleDevice(address: String, deviceName: String?) {
        if (!started) start()
        if (!hasConnectPermission()) {
            _status.value = _status.value.copy(missingBluetoothPermission = true)
            return
        }
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        stopBleDeviceScan()
        val resolvedName = deviceName?.takeIf(String::isNotBlank) ?: safeDeviceName(device) ?: address
        val binding = PttKeyBinding(
            btTransport = BluetoothPttTransport.BLE_GATT,
            btDeviceAddress = address,
            btDeviceName = resolvedName,
        )
        recordLastEvent("正在连接 BLE 手咪: $resolvedName")
        persistAndEmit(binding)
        closeGattDevice(address)
        connectGattDevice(device, autoConnect = false)
    }

    fun refreshMediaSession() {
        if (!started) return
        if (shouldHoldMediaSession()) {
            refreshMediaSessionInternal(reassertPriority = true)
        }
    }

    fun onBindingChanged(binding: PttKeyBinding) {
        currentBinding = binding
        if (!started && binding.btTransport != BluetoothPttTransport.NONE) {
            start()
        }
        updateMediaSessionState()
        if (!learning) {
            // Keep auto-connected SPP sockets alive for connected Classic BT speaker-mics so
            // native SPP press/release can override AVRCP 87/88 during HFP SCO.
            val savedAddr = binding.btDeviceAddress
            gattClients.keys.filter { !it.equals(savedAddr, ignoreCase = true) || binding.btTransport != BluetoothPttTransport.BLE_GATT }
                .forEach(::closeGattDevice)
            reconnectSavedBinding()
            autoConnectConnectedClassicSpp()
        }
    }

    fun setLearning(enabled: Boolean, ignoreMediaKeys: Boolean = false) {
        if (!started && enabled) start()
        learning = enabled
        ignoreMediaKeysInLearning = enabled && ignoreMediaKeys
        val missingPerm = enabled && !hasConnectPermission()
        _status.value = _status.value.copy(
            learning = enabled,
            ignoreMediaKeys = ignoreMediaKeysInLearning,
            probeSummary = if (enabled) "" else _status.value.probeSummary,
            missingBluetoothPermission = missingPerm,
        )
        updateMediaSessionState(reassertPriority = enabled && !ignoreMediaKeysInLearning)
        if (enabled) {
            pendingRefinement = null
            startLearningProbes()
        } else {
            mainHandler.removeCallbacks(stopBleScanRunnable)
            stopBleScanInternal()
            // Keep only the active saved binding's connection after leaving learning mode
            onBindingChanged(currentBinding)
        }
    }

    /**
     * Handles `ACTION_MEDIA_BUTTON` KeyEvents delivered either through MediaSession or
     * `PttMediaButtonReceiver`. Returns true if consumed.
     */
    fun handleMediaKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP
        if (!isDown && !isUp) return false

        val now = SystemClock.elapsedRealtime()
        if (isDown && event.repeatCount == 0) {
            lastMediaKeyCode = code
            lastMediaKeyAtMs = now
        }

        val label = KeyEvent.keyCodeToString(code)
        if (learning) {
            if (ignoreMediaKeysInLearning) {
                if (isDown && event.repeatCount == 0) {
                    recordLastEvent("已跳过媒体键 $code ($label)，继续探测 SPP / BLE / HFP AT...")
                }
                return true
            }
            if (isDown && event.repeatCount == 0) {
                val inferredRelease = inferSplitReleaseKeyCode(code)
                captureMediaKey(code, inferredRelease)
            }
            return true
        }

        // Check if this is the release key of a just-learned split-key binding
        if (isDown && event.repeatCount == 0 && refineMediaReleaseKey(code)) {
            return true
        }

        val binding = currentBinding
        val matchesBinding = binding.matchesKey(code)
        val isBuiltInMediaKey = code in BUILTIN_MEDIA_PTT_KEYS
        if (!matchesBinding && !isBuiltInMediaKey) return false

        recordLastEvent("媒体键: $label (${if (isDown) "按下" else "松开"})")

        // Split-key mode (e.g. KEYCODE_MEDIA_NEXT 87 on press, KEYCODE_MEDIA_PREVIOUS 88 on release;
        // or KEYCODE_MEDIA_PLAY 126 on press, KEYCODE_MEDIA_PAUSE 127 on release)
        val splitDownCode = binding.keyCode.takeIf { binding.releaseKeyCode != null }
            ?: when (code) {
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_NEXT
                else -> null
            }
        val splitUpCode = binding.releaseKeyCode
            ?: when (code) {
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> null
            }

        if (splitDownCode != null && splitUpCode != null && (code == splitDownCode || code == splitUpCode)) {
            if (isDown && event.repeatCount == 0) {
                dispatchMediaPttState(code == splitDownCode)
            }
            return true
        }

        // Hold-style media key (ACTION_DOWN -> PTT on, ACTION_UP -> PTT off)
        if (isDown && event.repeatCount == 0) {
            dispatchMediaPttState(true)
        } else if (isUp) {
            dispatchMediaPttState(false)
        }
        return true
    }

    private fun handleTransportControlFallback(keyCode: Int, fallbackDown: Boolean) {
        val now = SystemClock.elapsedRealtime()
        // If onMediaButtonEvent already processed this key within 80ms, skip duplicate callback
        if (lastMediaKeyCode == keyCode && now - lastMediaKeyAtMs < 80L) return
        lastMediaKeyCode = keyCode
        lastMediaKeyAtMs = now

        if (learning) {
            if (ignoreMediaKeysInLearning) {
                recordLastEvent("已跳过媒体控制 $keyCode，继续探测 SPP / BLE / HFP AT...")
                return
            }
            captureMediaKey(keyCode, inferSplitReleaseKeyCode(keyCode))
            return
        }
        if (refineMediaReleaseKey(keyCode)) return

        val binding = currentBinding
        val down = when {
            binding.releaseKeyCode != null && binding.keyCode == keyCode -> true
            binding.releaseKeyCode == keyCode -> false
            binding.btTransport == BluetoothPttTransport.MEDIA_BUTTON || binding.matchesKey(keyCode) || sessionActive -> fallbackDown
            else -> return
        }
        recordLastEvent("媒体控制: ${KeyEvent.keyCodeToString(keyCode)} (${if (down) "按下" else "松开"})")
        dispatchMediaPttState(down)
    }

    private fun dispatchMediaPttState(down: Boolean) {
        val now = SystemClock.elapsedRealtime()
        // If a native protocol (SPP / BLE / HFP AT) just handled a PTT transition on this headset,
        // ignore the duplicate AVRCP media key that dual-mode speaker-mics often emit alongside it.
        if (now - lastNativeBtPttAtMs < NATIVE_PTT_DEDUP_MS) {
            Log.d(TAG, "Ignoring duplicate AVRCP media key ($down) within native BT PTT window")
            return
        }
        // Anti-stuck-TX fallback for pure AVRCP speaker-mics whose HFP SCO swallows the release key:
        // if already transmitting via a Bluetooth media key and the press key arrives again after
        // >= 700ms, toggle transmission OFF so the user never has to touch the phone screen.
        val effectiveDown = if (down && appTransmitting &&
            lastBluetoothMediaPttDownAtMs > 0L &&
            (now - lastBluetoothMediaPttDownAtMs) >= MEDIA_TOGGLE_STOP_GUARD_MS
        ) {
            Log.i(TAG, "Media PTT pressed again while already transmitting; toggling TX off")
            false
        } else {
            down
        }
        if (lastDispatchedPttDown == effectiveDown && now - lastDispatchedPttAtMs < 60L) return
        lastDispatchedPttDown = effectiveDown
        lastDispatchedPttAtMs = now
        if (effectiveDown) lastBluetoothMediaPttDownAtMs = now
        BluetoothPttDiagLog.record("BT", "dispatchMediaPtt($effectiveDown) raw=$down appTx=$appTransmitting bind=${currentBinding.btTransport}:${currentBinding.keyCode}/${currentBinding.releaseKeyCode}")
        dispatchBluetoothPtt(effectiveDown)
    }

    private fun dispatchNativeBtPttState(down: Boolean) {
        val now = SystemClock.elapsedRealtime()
        lastNativeBtPttAtMs = now
        lastNativeBtPttDown = down
        lastBluetoothMediaPttDownAtMs = 0L
        if (lastDispatchedPttDown == down && now - lastDispatchedPttAtMs < 40L) return
        lastDispatchedPttDown = down
        lastDispatchedPttAtMs = now
        BluetoothPttDiagLog.record("BT", "dispatchNativePtt($down)")
        dispatchBluetoothPtt(down)
    }

    private fun inferSplitReleaseKeyCode(downKeyCode: Int): Int? = when (downKeyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY -> KeyEvent.KEYCODE_MEDIA_PAUSE
        KeyEvent.KEYCODE_MEDIA_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY
        KeyEvent.KEYCODE_MEDIA_NEXT -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_NEXT
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> KeyEvent.KEYCODE_MEDIA_REWIND
        KeyEvent.KEYCODE_MEDIA_REWIND -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        else -> null
    }

    private fun captureMediaKey(downKeyCode: Int, releaseKeyCode: Int?) {
        val deviceName = activeBluetoothAudioDeviceName()
        val binding = PttKeyBinding(
            keyCode = downKeyCode,
            releaseKeyCode = releaseKeyCode,
            btTransport = BluetoothPttTransport.MEDIA_BUTTON,
            btDeviceName = deviceName,
        )
        recordLastEvent("已学到媒体键: ${KeyEvent.keyCodeToString(downKeyCode)}")
        commitLearnedBinding(binding, allowReleaseRefinement = releaseKeyCode == null)
    }

    private fun refineMediaReleaseKey(releaseCode: Int): Boolean {
        val pending = pendingRefinement ?: return false
        if (System.currentTimeMillis() > pending.expiresAtMs) {
            pendingRefinement = null
            return false
        }
        val b = pending.binding
        if (b.btTransport != BluetoothPttTransport.MEDIA_BUTTON) return false
        if (b.keyCode == releaseCode) return false
        pendingRefinement = null
        val updated = b.copy(releaseKeyCode = releaseCode)
        recordLastEvent("已补充松开媒体键: ${KeyEvent.keyCodeToString(releaseCode)}")
        persistAndEmit(updated)
        return true
    }

    private fun handleHfpVendorIntent(intent: Intent) {
        val command = intent.getStringExtra(BluetoothHeadset.EXTRA_VENDOR_SPECIFIC_HEADSET_EVENT_CMD)
        @Suppress("DEPRECATION")
        val rawArgs = intent.extras?.get(BluetoothHeadset.EXTRA_VENDOR_SPECIFIC_HEADSET_EVENT_ARGS)
        val argsList: List<Any?> = when (rawArgs) {
            is Array<*> -> rawArgs.toList()
            is IntArray -> rawArgs.toList()
            is Collection<*> -> rawArgs.toList()
            null -> emptyList()
            else -> listOf(rawArgs)
        }
        val device = extractBluetoothDevice(intent)
        val address = device?.address
        val deviceName = device?.let(::safeDeviceName) ?: activeBluetoothAudioDeviceName()
        val signal = BluetoothPttProtocol.parseHfpVendorEvent(command, argsList)
        if (signal == null) {
            BluetoothPttDiagLog.record("HFP", "ignored cmd=$command args=${argsList.joinToString(",")} dev=$deviceName")
            return
        }
        BluetoothPttDiagLog.record("HFP", "at=${signal.payload} down=${signal.isDown} dev=$deviceName")

        Log.i(TAG, "HFP vendor AT from $deviceName ($address): ${signal.payload} inferredDown=${signal.isDown}")
        recordLastEvent("HFP AT: ${signal.payload}${deviceName?.let { " ($it)" }.orEmpty()}")

        if (learning) {
            val inferredUp = BluetoothPttProtocol.inferReleasePayload(signal.payload)
            val binding = PttKeyBinding(
                btTransport = BluetoothPttTransport.HFP_AT,
                btDeviceAddress = address,
                btDeviceName = deviceName,
                btCharacteristicUuid = signal.command,
                btDownPayload = signal.payload,
                btUpPayload = inferredUp,
            )
            commitLearnedBinding(binding, allowReleaseRefinement = true)
            return
        }

        if (tryRefinePendingPayload(BluetoothPttTransport.HFP_AT, address, signal.command, signal.payload)) {
            return
        }

        val binding = currentBinding
        if (binding.btTransport == BluetoothPttTransport.HFP_AT) {
            val match = BluetoothPttProtocol.matchPayload(binding, signal.payload)
            if (match != null) {
                dispatchNativeBtPttState(match)
                return
            }
        }
        val inferredDown = signal.isDown
        if (BluetoothPttProtocol.isBuiltInHfpPttCommand(signal.command) && inferredDown != null) {
            dispatchNativeBtPttState(inferredDown)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLearningProbes() {
        if (!hasConnectPermission()) {
            _status.value = _status.value.copy(missingBluetoothPermission = true)
            return
        }
        val manager = appContext.getSystemService(BluetoothManager::class.java) ?: return
        val adapter = manager.adapter ?: return
        if (!adapter.isEnabled) return

        // 1. Probe already-connected GATT devices
        runCatching {
            manager.getConnectedDevices(BluetoothProfile.GATT).forEach { device ->
                connectGattDevice(device, autoConnect = false)
            }
        }

        // 2. Probe bonded devices (both Classic SPP and BLE/Dual-mode)
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val sppCandidates = bonded
            .sortedByDescending { candidatePriority(it) }
            .filter { shouldProbeSpp(it) }
            .take(MAX_LEARNING_SPP_PROBES)
        sppCandidates.forEach { connectSppDevice(it) }

        val bleCandidates = bonded.filter { device ->
            val type = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)
            type == BluetoothDevice.DEVICE_TYPE_LE || type == BluetoothDevice.DEVICE_TYPE_DUAL
        }.take(MAX_LEARNING_GATT_PROBES)
        bleCandidates.forEach { device ->
            connectGattDevice(device, autoConnect = false)
        }

        val summaryNames = (sppCandidates + bleCandidates).mapNotNull(::safeDeviceName).distinct()
        _status.value = _status.value.copy(
            probeSummary = if (summaryNames.isNotEmpty()) {
                "正在探测设备：${summaryNames.joinToString("、")}"
            } else {
                "未发现已配对 SPP/BLE 设备，等待蓝牙扫描或 HFP AT..."
            },
        )

        // 3. Short BLE scan to discover unpaired/reconnecting BLE PTT buttons (e.g. Hytera POA47 / SM27W2 BLE)
        if (hasScanPermission()) {
            startBleScanInternal(adapter)
        }
    }

    @SuppressLint("MissingPermission")
    private fun probeDeviceForLearning(device: BluetoothDevice) {
        if (!hasConnectPermission()) return
        if (shouldProbeSpp(device)) connectSppDevice(device)
        val type = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)
        if (type == BluetoothDevice.DEVICE_TYPE_LE || type == BluetoothDevice.DEVICE_TYPE_DUAL) {
            connectGattDevice(device, autoConnect = false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun reconnectSavedBinding() {
        val binding = currentBinding
        val address = binding.btDeviceAddress?.takeIf(String::isNotBlank) ?: return
        if (binding.btTransport != BluetoothPttTransport.SPP && binding.btTransport != BluetoothPttTransport.BLE_GATT) return
        if (!hasConnectPermission()) {
            _status.value = _status.value.copy(missingBluetoothPermission = true)
            return
        }
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        when (binding.btTransport) {
            BluetoothPttTransport.SPP -> connectSppDevice(device, autoConnectAllowed = true)
            BluetoothPttTransport.BLE_GATT -> connectGattDevice(device, autoConnect = true)
            else -> Unit
        }
    }

    @SuppressLint("MissingPermission")
    private fun autoConnectConnectedClassicSpp() {
        if (!started || !hasConnectPermission()) return
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val connectedCandidates = bonded
            .filter { isClassicDeviceConnected(it) && shouldAutoConnectSpp(it) }
            .sortedByDescending { candidatePriority(it) }
            .take(MAX_LEARNING_SPP_PROBES)
        connectedCandidates.forEach { device ->
            connectSppDevice(device, autoConnectAllowed = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun isClassicDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val method = BluetoothDevice::class.java.getMethod("isConnected")
            (method.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun shouldAutoConnectSpp(device: BluetoothDevice): Boolean {
        val name = safeDeviceName(device).orEmpty()
        // SmartPTT explicitly excludes "NJX A8" from SPP auto-connect
        if (name.equals("NJX A8", ignoreCase = true)) return false
        val type = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)
        if (type == BluetoothDevice.DEVICE_TYPE_LE) return false
        return shouldProbeSpp(device)
    }

    @SuppressLint("MissingPermission")
    private fun connectSppDevice(device: BluetoothDevice, autoConnectAllowed: Boolean = false) {
        if (!hasConnectPermission()) return
        val address = device.address ?: return
        if (sppSockets.containsKey(address)) return
        val now = SystemClock.elapsedRealtime()
        val lastAttempt = sppLastAttemptAtMs[address] ?: 0L
        if (!learning && now - lastAttempt < SPP_RETRY_COOLDOWN_MS) return
        if (!sppConnecting.add(address)) return
        val name = safeDeviceName(device) ?: address
        ioExecutor.execute {
            try {
                if (!started) return@execute
                val isSavedSpp = currentBinding.btTransport == BluetoothPttTransport.SPP &&
                    currentBinding.btDeviceAddress.equals(address, ignoreCase = true)
                if (!learning && !isSavedSpp && !autoConnectAllowed) return@execute
                sppLastAttemptAtMs[address] = SystemClock.elapsedRealtime()

                val uuidsToTry = buildSppUuidsToTry(device)
                var connectedSocket: BluetoothSocket? = null
                for (uuid in uuidsToTry) {
                    // SmartPTT connects standard SPP via secure RFCOMM first; insecure RFCOMM
                    // hangs or fails on several Chinese PoC speaker-mic chips before falling back.
                    connectedSocket = tryOpenRfcommSocket(device, uuid, insecure = false)
                        ?: tryOpenRfcommSocket(device, uuid, insecure = true)
                    if (connectedSocket != null) break
                }
                val socket = connectedSocket ?: return@execute
                val existing = sppSockets.putIfAbsent(address, socket)
                if (existing != null) {
                    runCatching { socket.close() }
                    return@execute
                }
                sppDeviceNames[address] = name
                refreshConnectedLists()
                BluetoothPttDiagLog.record("SPP", "connected $name ($address)")
                Log.i(TAG, "SPP connected to $name ($address)")

                val buffer = ByteArray(1024)
                try {
                    val input = socket.inputStream
                    while (started && sppSockets[address] === socket) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        val chunk = buffer.copyOf(count)
                        val frames = BluetoothPttProtocol.parseSppChunk(chunk)
                        for (frame in frames) {
                            handleSppFrame(address, name, frame)
                        }
                    }
                } catch (e: IOException) {
                    Log.d(TAG, "SPP stream closed for $name ($address): ${e.message}")
                } finally {
                    if (lastNativeBtPttDown) {
                        dispatchNativeBtPttState(false)
                    }
                    closeSppDevice(address)
                }
            } finally {
                sppConnecting.remove(address)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryOpenRfcommSocket(device: BluetoothDevice, uuid: UUID, insecure: Boolean): BluetoothSocket? {
        return runCatching {
            val socket = if (insecure) {
                device.createInsecureRfcommSocketToServiceRecord(uuid)
            } else {
                device.createRfcommSocketToServiceRecord(uuid)
            }
            socket.connect()
            socket
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun buildSppUuidsToTry(device: BluetoothDevice): List<UUID> {
        val result = LinkedHashSet<UUID>()
        result.add(SPP_UUID)
        runCatching {
            device.uuids?.forEach { parcelUuid ->
                val u = parcelUuid.uuid
                // Also try any vendor-specific 128-bit RFCOMM UUID advertised by Hytera/PoC RSMs
                if (!u.toString().lowercase(Locale.ROOT).endsWith(BT_BASE_UUID_SUFFIX)) {
                    result.add(u)
                }
            }
        }
        return result.toList().take(3)
    }

    private fun handleSppFrame(address: String, deviceName: String, frame: String) {
        BluetoothPttDiagLog.record("SPP", "rx($deviceName): $frame")
        Log.i(TAG, "SPP frame from $deviceName ($address): $frame")
        recordLastEvent("SPP($deviceName): $frame")

        if (learning) {
            val inferredUp = BluetoothPttProtocol.inferReleasePayload(frame)
            val binding = PttKeyBinding(
                btTransport = BluetoothPttTransport.SPP,
                btDeviceAddress = address,
                btDeviceName = deviceName,
                btDownPayload = frame,
                btUpPayload = inferredUp,
            )
            commitLearnedBinding(binding, allowReleaseRefinement = true)
            return
        }

        if (tryRefinePendingPayload(BluetoothPttTransport.SPP, address, null, frame)) {
            return
        }

        val binding = currentBinding
        val matched = if (binding.btTransport == BluetoothPttTransport.SPP &&
            (binding.btDeviceAddress.isNullOrBlank() || binding.btDeviceAddress.equals(address, ignoreCase = true))
        ) {
            BluetoothPttProtocol.matchPayload(binding, frame)
                ?: BluetoothPttProtocol.inferSppPressState(frame)
        } else {
            // Auto-connected SPP: handle standard PoC SPP commands (C:BRGIN*/C:END*, +PTT=P/R, AT+P=P/AT+R=R)
            // directly so HFP speaker-mics never get stuck on AVRCP 87/88.
            BluetoothPttProtocol.inferSppPressState(frame)
        }
        if (matched != null) {
            if (matched && deviceName.equals("YY-BT-01P", ignoreCase = true)) {
                mainHandler.postDelayed({ dispatchNativeBtPttState(true) }, 300L)
            } else {
                dispatchNativeBtPttState(matched)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectGattDevice(device: BluetoothDevice, autoConnect: Boolean) {
        if (!hasConnectPermission()) return
        val address = device.address ?: return
        if (gattClients.containsKey(address)) return
        val name = safeDeviceName(device) ?: address
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gattDeviceNames[address] = name
                    refreshConnectedLists()
                    Log.i(TAG, "BLE GATT connected to $name ($address), discovering services")
                    runCatching { gatt.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.d(TAG, "BLE GATT disconnected from $name ($address) status=$status")
                    gattDescriptorQueues.remove(address)
                    gattPendingVerifyEnable.remove(address)
                    if (lastNativeBtPttDown) {
                        dispatchNativeBtPttState(false)
                    }
                    val isSavedBle = currentBinding.btTransport == BluetoothPttTransport.BLE_GATT &&
                        currentBinding.btDeviceAddress.equals(address, ignoreCase = true)
                    if (!started || (!autoConnect && !isSavedBle)) {
                        closeGattDevice(address)
                    } else {
                        gattDeviceNames.remove(address)
                        refreshConnectedLists()
                        // SmartPTT reconnects saved BLE PTT fobs/speaker-mics automatically
                        if (isSavedBle && !autoConnect) {
                            closeGattDevice(address)
                            mainHandler.postDelayed({
                                if (started && currentBinding.btTransport == BluetoothPttTransport.BLE_GATT &&
                                    currentBinding.btDeviceAddress.equals(address, ignoreCase = true)
                                ) {
                                    connectGattDevice(device, autoConnect = true)
                                }
                            }, 1_500L)
                        }
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                // SmartPTT PTT-Z handshake: service 00004100 requires writing a 10-byte MAC-derived
                // verify token to characteristic 00004103 before enabling notifications on 00004102.
                val pttZService = gatt.services.orEmpty().firstOrNull {
                    it.uuid.toString().equals(BluetoothPttProtocol.PTT_Z_SERVICE_UUID, ignoreCase = true)
                }
                val verifyChar = pttZService?.characteristics.orEmpty().firstOrNull {
                    it.uuid.toString().equals(BluetoothPttProtocol.PTT_Z_VERIFY_CHAR_UUID, ignoreCase = true)
                }
                if (verifyChar != null) {
                    val verifyPayload = BluetoothPttProtocol.buildPttZVerifyPayload(address)
                    if (verifyPayload != null) {
                        Log.i(TAG, "Writing PTT-Z BLE verification handshake to $name ($address)")
                        gattPendingVerifyEnable.add(address)
                        val wrote = writeGattCharacteristic(gatt, verifyChar, verifyPayload)
                        if (wrote) return
                        gattPendingVerifyEnable.remove(address)
                    }
                }
                subscribeBleNotifications(gatt, address)
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                if (gattPendingVerifyEnable.remove(address)) {
                    Log.i(TAG, "PTT-Z verify write completed (status=$status) for $name ($address); enabling notifications")
                    subscribeBleNotifications(gatt, address)
                }
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                writeNextDescriptor(gatt, address)
            }

            @Deprecated("Required on API 24-32")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                handleBleNotification(address, name, characteristic.uuid.toString(), bytes)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handleBleNotification(address, name, characteristic.uuid.toString(), value)
            }
        }

        mainHandler.post {
            if (!started || gattClients.containsKey(address)) return@post
            val gatt = runCatching {
                device.connectGatt(appContext, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
            }.getOrNull()
            if (gatt != null) {
                gattClients[address] = gatt
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeGattCharacteristic(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        payload: ByteArray,
    ): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(
                characteristic,
                payload,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
            ) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = payload
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun subscribeBleNotifications(gatt: BluetoothGatt, address: String) {
        val targetCharUuid = if (!learning && currentBinding.btTransport == BluetoothPttTransport.BLE_GATT) {
            currentBinding.btCharacteristicUuid?.takeIf(String::isNotBlank)?.lowercase(Locale.ROOT)
        } else {
            null
        }
        val allChars = gatt.services.orEmpty().flatMap { it.characteristics.orEmpty() }
        // Prefer exact saved characteristic, then SmartPTT's 6 known PoC BLE PTT characteristics,
        // and only fall back to all non-ignored notify/indicate characteristics if none matched.
        val preferredChars = when {
            targetCharUuid != null -> allChars.filter { it.uuid.toString().equals(targetCharUuid, ignoreCase = true) }
            else -> {
                val known = allChars.filter { BluetoothPttProtocol.isKnownBlePttCharacteristic(it.uuid.toString()) }
                if (known.isNotEmpty()) known else allChars.filterNot { BluetoothPttProtocol.isIgnoredBleCharacteristic(it.uuid.toString()) }
            }
        }
        val queue = ArrayDeque<Pair<BluetoothGattCharacteristic, ByteArray>>()
        for (char in preferredChars) {
            val props = char.properties
            val canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
            val canIndicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            if (!canNotify && !canIndicate) continue
            val cccd = char.getDescriptor(CCCD_UUID) ?: continue
            val value = if (canNotify) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            runCatching { gatt.setCharacteristicNotification(char, true) }
            queue.add(char to value)
        }
        if (queue.isNotEmpty()) {
            gattSubscribingAtMs[address] = System.currentTimeMillis()
            gattDescriptorQueues[address] = queue
            writeNextDescriptor(gatt, address)
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeNextDescriptor(gatt: BluetoothGatt, address: String) {
        val queue = gattDescriptorQueues[address] ?: return
        val next = queue.poll() ?: run {
            gattDescriptorQueues.remove(address)
            return
        }
        val (char, value) = next
        val cccd = char.getDescriptor(CCCD_UUID)
        if (cccd == null) {
            writeNextDescriptor(gatt, address)
            return
        }
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
        }.getOrDefault(false)
        if (!ok) {
            writeNextDescriptor(gatt, address)
        }
    }

    private fun handleBleNotification(address: String, deviceName: String, charUuid: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val hex = BluetoothPttProtocol.encodeHex(bytes)
        val shortUuid = charUuid.lowercase(Locale.ROOT).removePrefix("0000").substringBefore('-').uppercase(Locale.ROOT)
        Log.i(TAG, "BLE notify from $deviceName ($address) char=$shortUuid hex=$hex")
        recordLastEvent("BLE($deviceName $shortUuid): $hex")

        if (learning) {
            // Skip initial zero-only status dump right after subscribing
            val subscribedAt = gattSubscribingAtMs[address] ?: 0L
            if (hex.all { it == '0' } && System.currentTimeMillis() - subscribedAt < 800L) return
            val inferredUp = BluetoothPttProtocol.inferBleReleaseHex(hex)
            val binding = PttKeyBinding(
                btTransport = BluetoothPttTransport.BLE_GATT,
                btDeviceAddress = address,
                btDeviceName = deviceName,
                btCharacteristicUuid = charUuid,
                btDownPayload = hex,
                btUpPayload = inferredUp,
            )
            commitLearnedBinding(binding, allowReleaseRefinement = true)
            return
        }

        if (tryRefinePendingPayload(BluetoothPttTransport.BLE_GATT, address, charUuid, hex)) {
            return
        }

        val binding = currentBinding
        if (binding.btTransport == BluetoothPttTransport.BLE_GATT &&
            binding.btDeviceAddress.equals(address, ignoreCase = true) &&
            (binding.btCharacteristicUuid.isNullOrBlank() || binding.btCharacteristicUuid.equals(charUuid, ignoreCase = true))
        ) {
            val matched = BluetoothPttProtocol.matchPayload(binding, hex)
                ?: BluetoothPttProtocol.inferBlePressState(deviceName, bytes)
            if (matched != null) {
                dispatchNativeBtPttState(matched)
            }
        } else if (BluetoothPttProtocol.isKnownBlePttCharacteristic(charUuid)) {
            BluetoothPttProtocol.inferBlePressState(deviceName, bytes)?.let { inferred ->
                dispatchNativeBtPttState(inferred)
            }
        }
    }

    private fun commitLearnedBinding(binding: PttKeyBinding, allowReleaseRefinement: Boolean) {
        learning = false
        ignoreMediaKeysInLearning = false
        mainHandler.removeCallbacks(stopBleScanRunnable)
        stopBleScanInternal()
        pendingRefinement = if (allowReleaseRefinement) {
            PendingReleaseRefinement(binding, System.currentTimeMillis() + RELEASE_REFINEMENT_WINDOW_MS)
        } else {
            null
        }
        persistAndEmit(binding)
    }

    private fun tryRefinePendingPayload(
        transport: BluetoothPttTransport,
        address: String?,
        characteristicUuid: String?,
        payload: String,
    ): Boolean {
        val pending = pendingRefinement ?: return false
        if (System.currentTimeMillis() > pending.expiresAtMs) {
            pendingRefinement = null
            return false
        }
        val b = pending.binding
        if (b.btTransport != transport) return false
        if (b.btDeviceAddress != null && address != null && !b.btDeviceAddress.equals(address, ignoreCase = true)) {
            return false
        }
        if (b.btCharacteristicUuid != null && characteristicUuid != null &&
            !b.btCharacteristicUuid.equals(characteristicUuid, ignoreCase = true)
        ) {
            return false
        }
        if (payload.equals(b.btDownPayload, ignoreCase = true)) return true
        pendingRefinement = null
        if (!payload.equals(b.btUpPayload, ignoreCase = true)) {
            val updated = b.copy(btUpPayload = payload)
            recordLastEvent("已补充松开信号: $payload")
            persistAndEmit(updated)
        }
        return true
    }

    private fun persistAndEmit(binding: PttKeyBinding) {
        currentBinding = binding
        store.save(binding)
        _status.value = _status.value.copy(learning = false, ignoreMediaKeys = false)
        PttKeyBindingBus.bindings.tryEmit(binding)
    }

    private fun shouldHoldMediaSession(): Boolean {
        if (!started) return false
        val b = currentBinding
        return learning ||
            sessionActive ||
            b.btTransport == BluetoothPttTransport.MEDIA_BUTTON ||
            (b.keyCode != null && isMediaKeyCode(b.keyCode!!)) ||
            (b.releaseKeyCode != null && isMediaKeyCode(b.releaseKeyCode!!))
    }

    private fun updateMediaSessionState(reassertPriority: Boolean = false) {
        val needSession = shouldHoldMediaSession()
        mainHandler.post {
            if (needSession) {
                ensureMediaSessionActive(reassertPriority = reassertPriority)
            } else {
                releaseMediaSession()
            }
        }
    }

    private fun scheduleMediaSessionReconnectRefresh() {
        if (!shouldHoldMediaSession()) return
        mainHandler.removeCallbacks(mediaRefreshEarlyRunnable)
        mainHandler.removeCallbacks(mediaRefreshLateRunnable)
        mainHandler.postDelayed(mediaRefreshEarlyRunnable, BT_RECONNECT_REFRESH_EARLY_MS)
        mainHandler.postDelayed(mediaRefreshLateRunnable, BT_RECONNECT_REFRESH_LATE_MS)
    }

    private fun refreshMediaSessionInternal(reassertPriority: Boolean) {
        if (!shouldHoldMediaSession()) return
        ensureMediaSessionActive(reassertPriority = reassertPriority)
    }

    private fun useLegacyMediaButtonOnly(): Boolean =
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.R

    private fun ensureMediaSessionActive(reassertPriority: Boolean = false) {
        if (useLegacyMediaButtonOnly()) {
            // SmartPTT 9.7.4 architecture on Android 7–11 (including Hytera PDC690 Android 10):
            // do NOT create a MediaSession (which causes Android 10 AvrcpTargetService/MediaPlayerList
            // to suppress AVRCP 88 release keys while HFP SCO is active). Use AudioManager's legacy
            // registerMediaButtonEventReceiver(PttMediaButtonReceiver) directly instead.
            val existing = mediaSession
            if (existing != null) {
                mediaSession = null
                runCatching {
                    existing.isActive = false
                    existing.release()
                }
            }
            if (!legacyMediaReceiverRegistered || reassertPriority) {
                unregisterLegacyMediaButtonReceiver()
                registerLegacyMediaButtonReceiver()
                legacyMediaReceiverRegistered = true
                playSilentMediaSessionKick()
            }
            _status.value = _status.value.copy(mediaSessionActive = legacyMediaReceiverRegistered)
            return
        }
        val activePlayback = learning || sessionActive || appTransmitting
        val mediaAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        if (mediaSession == null) {
            val session = runCatching {
                MediaSession(appContext, "nrl-ptt-bt").apply {
                    @Suppress("DEPRECATION")
                    setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
                    setPlaybackToLocal(mediaAttrs)
                    setCallback(mediaCallback, mainHandler)
                    setMetadata(
                        MediaMetadata.Builder()
                            .putString(MediaMetadata.METADATA_KEY_TITLE, "NRL PTT")
                            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Bluetooth PTT")
                            .putLong(MediaMetadata.METADATA_KEY_DURATION, 3_600_000L)
                            .build(),
                    )
                    val mbIntent = Intent(appContext, PttMediaButtonReceiver::class.java)
                        .setAction(Intent.ACTION_MEDIA_BUTTON)
                    val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    val pi = PendingIntent.getBroadcast(appContext, MEDIA_BUTTON_REQUEST_CODE, mbIntent, piFlags)
                    @Suppress("DEPRECATION")
                    setMediaButtonReceiver(pi)
                    setPlaybackState(buildPlaybackState(active = activePlayback))
                    isActive = true
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to create MediaSession: ${err.message}")
            }.getOrNull()
            mediaSession = session
            if (session != null) {
                registerLegacyMediaButtonReceiver()
                playSilentMediaSessionKick()
            }
        } else {
            runCatching {
                mediaSession?.apply {
                    if (reassertPriority) {
                        isActive = false
                    }
                    setPlaybackState(buildPlaybackState(active = activePlayback))
                    isActive = true
                }
            }
            if (reassertPriority) {
                registerLegacyMediaButtonReceiver()
                playSilentMediaSessionKick()
            }
        }
        _status.value = _status.value.copy(mediaSessionActive = mediaSession?.isActive == true)
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyMediaButtonReceiver() {
        runCatching {
            val am = appContext.getSystemService(AudioManager::class.java) ?: return
            am.registerMediaButtonEventReceiver(ComponentName(appContext, PttMediaButtonReceiver::class.java))
            BluetoothPttDiagLog.record("BT", "registerMediaButtonEventReceiver(legacyOnly=${useLegacyMediaButtonOnly()})")
        }
    }

    @Suppress("DEPRECATION")
    private fun unregisterLegacyMediaButtonReceiver() {
        runCatching {
            val am = appContext.getSystemService(AudioManager::class.java) ?: return
            am.unregisterMediaButtonEventReceiver(ComponentName(appContext, PttMediaButtonReceiver::class.java))
        }
    }

    private fun buildPlaybackState(active: Boolean): PlaybackState =
        PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_STOP or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_FAST_FORWARD or
                    PlaybackState.ACTION_REWIND,
            )
            .setState(
                if (active) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                1_000L,
                if (active) 1.0f else 0.0f,
                SystemClock.elapsedRealtime(),
            )
            .build()

    /**
     * Wakes up a Bluetooth A2DP speaker amplifier after HFP SCO teardown by writing 220ms of a
     * smooth, Hann-windowed low-frequency tone (-38 dBFS, 45 Hz) on USAGE_MEDIA directly to the
     * A2DP output device. Exact zeros and ±1 LSB dither are quantized to silence by Bluetooth
     * SBC/AAC codecs and fail to wake noise-gated speaker-mic DACs (e.g. AIRTWS).
     */
    fun playA2dpWakePulse() {
        ioExecutor.execute {
            val sampleRate = 16_000
            val count = 3_520 // 220ms
            val frames = ShortArray(count) { idx ->
                val window = 0.5 * (1.0 - kotlin.math.cos(2.0 * Math.PI * idx / (count - 1)))
                val carrier = kotlin.math.sin(2.0 * Math.PI * 45.0 * idx / sampleRate)
                (400.0 * window * carrier).toInt().coerceIn(-32768, 32767).toShort()
            }
            val bufferBytes = frames.size * 2
            var track: AudioTrack? = null
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    val am = appContext.getSystemService(AudioManager::class.java)
                    val a2dp = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                        ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
                    if (a2dp != null) {
                        runCatching { track.preferredDevice = a2dp }
                    }
                    track.write(frames, 0, frames.size)
                    track.play()
                    Thread.sleep(60L)
                    val routed = runCatching { track.routedDevice?.let { "${it.type}:${it.productName}" } }.getOrNull()
                    BluetoothPttDiagLog.record("BT", "playA2dpWakePulse() pref=${a2dp?.type} routed=$routed")
                    Thread.sleep(180L)
                    track.stop()
                }
            } catch (t: Throwable) {
                BluetoothPttDiagLog.record("BT", "playA2dpWakePulse() err=${t.message}")
                Log.d(TAG, "A2DP wake pulse skipped: ${t.message}")
            } finally {
                runCatching { track?.release() }
            }
        }
    }

    /**
     * Plays a 40ms zero-amplitude silent frame on USAGE_MEDIA without taking audio focus.
     * Android's MediaSessionService only keeps Bluetooth AVRCP media button routing (e.g.
     * KEYCODE_MEDIA_NEXT 87 / KEYCODE_MEDIA_PREVIOUS 88) attached to a MediaSession after BT
     * disconnect/reconnect when that app has recent USAGE_MEDIA playback activity.
     */
    private fun playSilentMediaSessionKick(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastAudioKickAtMs < SILENT_KICK_THROTTLE_MS) return
        lastAudioKickAtMs = now
        ioExecutor.execute {
            val sampleRate = 8_000
            val silence = ShortArray(320) // 40ms of exact zeros
            val bufferBytes = silence.size * 2
            var track: AudioTrack? = null
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.write(silence, 0, silence.size)
                    track.play()
                    Thread.sleep(50L)
                    track.stop()
                }
            } catch (t: Throwable) {
                Log.d(TAG, "Silent MediaSession kick skipped: ${t.message}")
            } finally {
                runCatching { track?.release() }
            }
        }
    }

    private fun releaseMediaSession() {
        unregisterLegacyMediaButtonReceiver()
        legacyMediaReceiverRegistered = false
        val existing = mediaSession
        mediaSession = null
        if (existing != null) {
            runCatching {
                existing.isActive = false
                existing.release()
            }
        }
        _status.value = _status.value.copy(mediaSessionActive = false)
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanInternal(adapter: BluetoothAdapter, durationMs: Long = BLE_LEARNING_SCAN_MS) {
        if (bleScanning || !hasScanPermission()) return
        val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull() ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val ok = runCatching {
            scanner.startScan(null, settings, bleScanCallback)
            true
        }.getOrDefault(false)
        if (ok) {
            bleScanning = true
            _status.value = _status.value.copy(bleScanning = true)
            mainHandler.removeCallbacks(stopBleScanRunnable)
            mainHandler.postDelayed(stopBleScanRunnable, durationMs)
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScanInternal() {
        val wasScanning = bleScanning
        bleScanning = false
        manualBleScanActive = false
        if (wasScanning) {
            _status.value = _status.value.copy(bleScanning = false)
        }
        if (!wasScanning || !hasScanPermission()) return
        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        runCatching { adapter.bluetoothLeScanner?.stopScan(bleScanCallback) }
    }

    private fun publishDiscoveredBleDevices() {
        val sorted = discoveredBleMap.values
            .sortedWith(compareByDescending<DiscoveredBleDevice> { it.likelyPtt }.thenByDescending { it.rssi })
            .take(20)
        _status.value = _status.value.copy(discoveredBleDevices = sorted)
    }

    private fun registerBluetoothReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT)
            addAction(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            HFP_COMPANY_IDS.forEach { companyId ->
                addCategory("${BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY}.$companyId")
            }
        }
        runCatching {
            ContextCompat.registerReceiver(appContext, bluetoothReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "registerBluetoothReceiver failed: ${err.message}")
        }
    }

    private fun unregisterBluetoothReceiver() {
        if (!receiverRegistered) return
        receiverRegistered = false
        runCatching { appContext.unregisterReceiver(bluetoothReceiver) }
    }

    private fun registerAudioDeviceCallback() {
        if (audioDeviceCallbackRegistered) return
        val am = appContext.getSystemService(AudioManager::class.java) ?: return
        runCatching {
            am.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            audioDeviceCallbackRegistered = true
        }
    }

    private fun unregisterAudioDeviceCallback() {
        if (!audioDeviceCallbackRegistered) return
        audioDeviceCallbackRegistered = false
        val am = appContext.getSystemService(AudioManager::class.java) ?: return
        runCatching { am.unregisterAudioDeviceCallback(audioDeviceCallback) }
    }

    private fun closeSppDevice(address: String) {
        val socket = sppSockets.remove(address)
        sppDeviceNames.remove(address)
        if (socket != null) {
            runCatching { socket.close() }
        }
        refreshConnectedLists()
    }

    private fun closeAllSpp() {
        sppSockets.keys.toList().forEach(::closeSppDevice)
    }

    @SuppressLint("MissingPermission")
    private fun closeGattDevice(address: String) {
        val gatt = gattClients.remove(address)
        gattDeviceNames.remove(address)
        gattSubscribingAtMs.remove(address)
        gattDescriptorQueues.remove(address)
        gattPendingVerifyEnable.remove(address)
        if (gatt != null) {
            runCatching {
                gatt.disconnect()
                gatt.close()
            }
        }
        refreshConnectedLists()
    }

    private fun closeAllGatt() {
        gattClients.keys.toList().forEach(::closeGattDevice)
    }

    private fun refreshConnectedLists() {
        _status.value = _status.value.copy(
            connectedSppDevices = sppDeviceNames.values.distinct().sorted(),
            connectedBleDevices = gattDeviceNames.values.distinct().sorted(),
        )
    }

    private fun recordLastEvent(summary: String) {
        _status.value = _status.value.copy(lastEventSummary = summary)
    }

    private fun dispatchBluetoothPtt(down: Boolean) {
        if (down && ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Bluetooth PTT ignored: RECORD_AUDIO not granted")
            return
        }
        if (SystemPttBus.subscriptionCount.value > 0) {
            SystemPttBus.actions.tryEmit(down)
        } else if (down) {
            SessionRestoreBus.requests.tryEmit(true)
        }
    }

    private fun hasConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    private fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String? =
        if (!hasConnectPermission()) null else runCatching { device.name?.takeIf(String::isNotBlank) }.getOrNull()

    @SuppressLint("MissingPermission")
    private fun shouldProbeSpp(device: BluetoothDevice): Boolean {
        val name = safeDeviceName(device).orEmpty().lowercase(Locale.ROOT)
        if (PTT_DEVICE_KEYWORDS.any { name.contains(it) }) return true
        val hasSppUuid = runCatching {
            device.uuids?.any { it.uuid == SPP_UUID } == true
        }.getOrDefault(false)
        if (hasSppUuid) return true
        val majorClass = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()
        return majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO
    }

    @SuppressLint("MissingPermission")
    private fun candidatePriority(device: BluetoothDevice): Int {
        var score = 0
        val name = safeDeviceName(device).orEmpty().lowercase(Locale.ROOT)
        if (name.contains("hytera") || name.contains("sm27") || name.contains("poa") || name.contains("ehw")) score += 100
        if (PTT_DEVICE_KEYWORDS.any { name.contains(it) }) score += 50
        if (device.address.orEmpty().uppercase(Locale.ROOT).startsWith("64:69:BC")) score += 100
        if (runCatching { device.uuids?.any { it.uuid == SPP_UUID } == true }.getOrDefault(false)) score += 30
        return score
    }

    private fun isLikelyPttBleDevice(name: String?, serviceUuids: List<String>): Boolean {
        val lowerName = name.orEmpty().lowercase(Locale.ROOT)
        if (PTT_DEVICE_KEYWORDS.any { lowerName.contains(it) }) return true
        return serviceUuids.any { uuid ->
            BluetoothPttProtocol.isKnownBlePttService(uuid) ||
                uuid.startsWith("00004100") ||
                uuid.startsWith("0000ffe0") ||
                uuid.startsWith("0000fff0") ||
                uuid.startsWith("0000ff01") ||
                uuid.startsWith("00001812") ||
                uuid.startsWith("6e400001")
        }
    }

    private fun activeBluetoothAudioDeviceName(): String? {
        val am = appContext.getSystemService(AudioManager::class.java) ?: return null
        return runCatching {
            am.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                }
                ?.productName
                ?.toString()
                ?.takeIf(String::isNotBlank)
        }.getOrNull()
    }

    private fun extractKeyEvent(intent: Intent): KeyEvent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    companion object {
        private const val TAG = "BluetoothPtt"
        private const val BT_BASE_UUID_SUFFIX = "-0000-1000-8000-00805f9b34fb"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
        private const val BLE_LEARNING_SCAN_MS = 12_000L
        private const val BLE_MANUAL_SCAN_MS = 25_000L
        private const val RELEASE_REFINEMENT_WINDOW_MS = 3_500L
        private const val BT_RECONNECT_REFRESH_EARLY_MS = 350L
        private const val BT_RECONNECT_REFRESH_LATE_MS = 1_500L
        private const val SILENT_KICK_THROTTLE_MS = 1_000L
        private const val SPP_RETRY_COOLDOWN_MS = 15_000L
        private const val NATIVE_PTT_DEDUP_MS = 600L
        private const val MEDIA_TOGGLE_STOP_GUARD_MS = 700L
        private const val MEDIA_BUTTON_REQUEST_CODE = 99
        private const val MAX_LEARNING_SPP_PROBES = 4
        private const val MAX_LEARNING_GATT_PROBES = 4

        private val HFP_COMPANY_IDS = listOf(
            0,    // Ericsson
            8,    // Motorola
            10,   // CSR (used in Hytera SM27W1/SM27W2)
            15,   // Broadcom
            29,   // Qualcomm
            70,   // MediaTek
            76,   // Apple
            85,   // Plantronics (+XEVENT)
            93,   // Realtek
            103,  // Jabra
            148,  // Airoha
            224,  // Google
            255,  // Generic / OEM
        )

        private val BUILTIN_MEDIA_PTT_KEYS = setOf(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            PttKeyBinding.HYTERA_P60_KEY_CODE,
        )

        private val ALL_MEDIA_KEY_CODES = setOf(
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_VOICE_ASSIST,
        )

        fun isMediaKeyCode(keyCode: Int): Boolean = keyCode in ALL_MEDIA_KEY_CODES

        private val PTT_DEVICE_KEYWORDS = listOf(
            "hytera", "sm27", "sm25", "poa47", "poa121", "ehw",
            "ptt", "rsm", "mic", "b01", "b02", "inrico", "hys",
            "zello", "poc", "aina", "pryme", "klein", "dellking",
            "elet-ptt", "btctr", "ptt-z", "yy-bt", "njx", "airtws",
        )

        @Volatile private var instance: BluetoothPttController? = null

        fun getInstance(context: Context): BluetoothPttController =
            instance ?: synchronized(this) {
                instance ?: BluetoothPttController(context.applicationContext).also { instance = it }
            }
    }
}
