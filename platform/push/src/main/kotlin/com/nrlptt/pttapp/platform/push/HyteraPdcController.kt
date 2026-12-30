package com.nrlptt.pttapp.platform.push

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.Log
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionSnapshot
import com.nrlptt.pttapp.model.HyteraPdcKey
import com.nrlptt.pttapp.model.HyteraPdcSideKeyDecoder
import com.nrlptt.pttapp.model.HyteraTopButtonDecoder
import com.nrlptt.pttapp.model.ShortcutPressType
import com.nrlptt.pttapp.model.ShortcutTrigger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class HyteraPdcDisplayStyle(
    val label: String,
    val description: String,
) {
    COMPACT("精简完整（默认）", "单行去掉全角括号，如 DMR TS2 46001 全国中文"),
    ULTRA_SHORT("超短紧凑（单行显全）", "压缩前缀腾出空间，如 D2 46001 全国中文 / N0 公共大厅"),
    NAME_FIRST("优先显示名称", "省去模式前缀留给名称，如 TS2 全国中文 / 公共大厅"),
    CODE_ONLY("仅时隙与组号", "短字符防截断，如 DMR TS2 TG46001 / NRL #0"),
}

data class HyteraPdcStatus(
    val supported: Boolean = false,
    val serviceBound: Boolean = false,
    val registered: Boolean = false,
    val dspKeyConnected: Boolean = false,
    val displayStyle: HyteraPdcDisplayStyle = HyteraPdcDisplayStyle.COMPACT,
    val nbRssi: Int = -1,
    val lastContact: String = "",
    val lastSpeaker: String = "",
    val inCall: Boolean = false,
) {
    /**
     * When `nbRssi == 0`, Hytera's DrmCallManager has intercepted physical PTT (keys 90/91/92)
     * and routes press/release directly to this app via IPocCallSrvListener.onPtt().
     */
    val pttInterceptedByThirdParty: Boolean get() = serviceBound && registered && nbRssi == 0
}

enum class HyteraPdcCallPhase(val callType: Int) {
    IDLE(-1),
    TX(5),
    RX(6),
}

object HyteraPdcDetector {
    const val SERVICE_PACKAGE = "com.dream.call"
    const val SERVICE_ACTION = "com.dream.service.3RD_PARTY_CALL_MANAGER_SERVICE"

    fun isSupported(context: Context): Boolean {
        val hasService = runCatching {
            val intent = Intent(SERVICE_ACTION).setPackage(SERVICE_PACKAGE)
            @Suppress("DEPRECATION")
            context.packageManager.resolveService(intent, 0) != null
        }.getOrDefault(false)
        val dreamHardware = readSystemProperty("ro.product.dream.hardware")
        return isHyteraPdcDevice(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            dreamHardware = dreamHardware,
            hasTpCallService = hasService,
        )
    }

    internal fun isHyteraPdcDevice(
        manufacturer: String,
        model: String,
        dreamHardware: String,
        hasTpCallService: Boolean,
    ): Boolean {
        if (!hasTpCallService) return false
        if (dreamHardware.isNotBlank()) return true
        val mfr = manufacturer.trim()
        val mdl = model.trim()
        return mfr.contains("Hytera", ignoreCase = true) ||
            mdl.startsWith("PDC", ignoreCase = true) ||
            mdl.startsWith("PTC", ignoreCase = true) ||
            mdl.startsWith("PDM", ignoreCase = true) ||
            hasTpCallService
    }

    private fun readSystemProperty(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String).orEmpty()
    }.getOrDefault("")
}

object HyteraPdcDisplayFormatter {
    private const val MAX_LCD_TEXT_LEN = 24

    fun phase(snapshot: CompanionSnapshot): HyteraPdcCallPhase = when {
        snapshot.isTransmitting -> HyteraPdcCallPhase.TX
        snapshot.isReceiving -> HyteraPdcCallPhase.RX
        else -> HyteraPdcCallPhase.IDLE
    }

    /**
     * Formats single-line contact/channel string displayed on Hytera's top dot-matrix LCD and
     * built-in system home card (`setPocContactName` / `setPocCallingContact`).
     * Hytera PDC680/690 system screens strictly render a single line (newlines are ignored).
     */
    fun contactName(
        snapshot: CompanionSnapshot,
        style: HyteraPdcDisplayStyle = HyteraPdcDisplayStyle.COMPACT,
    ): String {
        val mode = snapshot.network.name
        val rawDest = snapshot.destination.trim()
        val code = snapshot.channelCode.trim()
        val name = snapshot.channelName.trim()

        val cleaned = when (style) {
            HyteraPdcDisplayStyle.ULTRA_SHORT -> when (snapshot.network) {
                com.nrlptt.pttapp.model.CompanionNetwork.DMR -> {
                    val slotDigit = code.substringBefore(' ', "")
                        .removePrefix("TS")
                        .takeIf { it == "1" || it == "2" }
                        .orEmpty()
                    val tgNum = code.substringAfter("TG", "").substringBefore(' ').trim()
                    val prefix = if (slotDigit.isNotEmpty()) "D$slotDigit" else "D"
                    when {
                        tgNum.isNotEmpty() && name.isNotEmpty() -> "$prefix $tgNum $name"
                        tgNum.isNotEmpty() -> "$prefix TG$tgNum"
                        code.isNotEmpty() && name.isNotEmpty() -> "$prefix ${compactDmrCode(code)} $name"
                        code.isNotEmpty() -> "$prefix ${compactDmrCode(code)}"
                        else -> "$prefix ${stripModePrefix(rawDest, mode)}".trim()
                    }
                }
                com.nrlptt.pttapp.model.CompanionNetwork.NRL -> {
                    val roomNum = code.removePrefix("#").trim()
                    val prefix = if (roomNum.isNotEmpty()) "N$roomNum" else "N"
                    val label = name.ifEmpty { stripModePrefix(rawDest, mode) }
                    if (label.isNotEmpty()) "$prefix $label" else prefix
                }
                com.nrlptt.pttapp.model.CompanionNetwork.FMO -> {
                    val label = name.ifEmpty { stripModePrefix(rawDest, mode) }
                    if (label.isNotEmpty()) "F $label" else "F"
                }
            }
            HyteraPdcDisplayStyle.CODE_ONLY -> when (snapshot.network) {
                com.nrlptt.pttapp.model.CompanionNetwork.DMR -> {
                    if (code.isNotEmpty()) "$mode $code" else prefixMode(rawDest, mode)
                }
                com.nrlptt.pttapp.model.CompanionNetwork.NRL -> when {
                    code.isNotEmpty() && name.isNotEmpty() -> "$mode $code $name"
                    code.isNotEmpty() -> "$mode $code"
                    else -> prefixMode(rawDest, mode)
                }
                com.nrlptt.pttapp.model.CompanionNetwork.FMO -> {
                    if (code.isNotEmpty()) "$mode $code" else prefixMode(rawDest, mode)
                }
            }
            HyteraPdcDisplayStyle.NAME_FIRST -> when (snapshot.network) {
                com.nrlptt.pttapp.model.CompanionNetwork.DMR -> {
                    val slotPrefix = code.substringBefore(' ', "").takeIf { it.startsWith("TS") }.orEmpty()
                    when {
                        name.isNotEmpty() && slotPrefix.isNotEmpty() -> "$slotPrefix $name"
                        name.isNotEmpty() -> name
                        code.isNotEmpty() -> code
                        else -> stripModePrefix(rawDest, mode).ifEmpty { mode }
                    }
                }
                com.nrlptt.pttapp.model.CompanionNetwork.NRL,
                com.nrlptt.pttapp.model.CompanionNetwork.FMO,
                -> name.ifEmpty { stripModePrefix(rawDest, mode).ifEmpty { mode } }
            }
            HyteraPdcDisplayStyle.COMPACT -> when (snapshot.network) {
                com.nrlptt.pttapp.model.CompanionNetwork.DMR -> when {
                    code.isNotEmpty() && name.isNotEmpty() -> "$mode ${compactDmrCode(code)} $name"
                    code.isNotEmpty() -> "$mode $code"
                    else -> prefixMode(rawDest, mode)
                }
                com.nrlptt.pttapp.model.CompanionNetwork.NRL,
                com.nrlptt.pttapp.model.CompanionNetwork.FMO,
                -> prefixMode(rawDest, mode)
            }
        }
        return truncate(cleaned, MAX_LCD_TEXT_LEN)
    }

    /**
     * Concise speaker/caller callsign string for Hytera's top dot-matrix LCD and SessionWidget.
     */
    fun speakerName(snapshot: CompanionSnapshot): String = when (phase(snapshot)) {
        HyteraPdcCallPhase.TX -> truncate(snapshot.callsign.trim().ifBlank { "TX" }, MAX_LCD_TEXT_LEN)
        HyteraPdcCallPhase.RX -> truncate(
            snapshot.speaker.trim().ifBlank { snapshot.destination.trim().ifBlank { "RX" } },
            MAX_LCD_TEXT_LEN,
        )
        HyteraPdcCallPhase.IDLE -> ""
    }

    private fun compactDmrCode(code: String): String =
        code.replace(" TG", " ").replace("TG", "").trim()

    private fun prefixMode(rawDest: String, mode: String): String = when {
        rawDest.isEmpty() -> mode
        rawDest.equals(mode, ignoreCase = true) -> mode
        rawDest.startsWith("$mode ", ignoreCase = true) -> rawDest
        rawDest.startsWith("$mode·", ignoreCase = true) || rawDest.startsWith("$mode ·", ignoreCase = true) -> rawDest
        else -> "$mode $rawDest"
    }

    private fun stripModePrefix(rawDest: String, mode: String): String = when {
        rawDest.startsWith("$mode ", ignoreCase = true) -> rawDest.drop(mode.length + 1).trim()
        rawDest.startsWith("$mode·", ignoreCase = true) -> rawDest.drop(mode.length + 1).trim()
        rawDest.startsWith("$mode ·", ignoreCase = true) -> rawDest.drop(mode.length + 2).trim()
        else -> rawDest
    }

    private fun truncate(value: String, maxLen: Int): String {
        val normalized = value.replace('\n', ' ').replace('\r', ' ').trim()
        return if (normalized.length <= maxLen) normalized else normalized.take(maxLen)
    }
}

internal object HyteraPdcSnapshotPolicy {
    fun shouldAccept(incoming: CompanionSnapshot, current: CompanionSnapshot): Boolean {
        if (incoming.updatedAt <= 0L || current.updatedAt <= 0L) return true
        return incoming.updatedAt >= current.updatedAt
    }

    fun shouldResumeOnServiceStart(snapshot: CompanionSnapshot): Boolean =
        snapshot.connection == CompanionConnection.CONNECTED ||
            snapshot.connection == CompanionConnection.CONNECTING
}

private class HyteraTpCallBinderClient(private val managerBinder: IBinder) {
    private val callApi: IBinder? = transactBinder(
        managerBinder,
        DESCRIPTOR_MANAGER,
        TX_GET_DREAM_CALL_API,
    )
    private val pocApiEx: IBinder? = transactBinder(
        managerBinder,
        DESCRIPTOR_MANAGER,
        TX_GET_POC_CALL_API_EX,
    )

    val isReady: Boolean get() = callApi != null && pocApiEx != null

    fun setCallLibVersionInfo(version: Int, versionName: String) {
        val target = pocApiEx ?: return
        transactUnit(target, DESCRIPTOR_POC_EX, TX_SET_CALL_LIB_VERSION_INFO) { data ->
            data.writeInt(version)
            data.writeString(versionName)
        }
    }

    fun addDreamCallSrvListener(listener: IBinder, binderType: Int, packageName: String): Boolean {
        val target = pocApiEx ?: return false
        return transactBoolean(target, DESCRIPTOR_POC_EX, TX_ADD_DREAM_CALL_SRV_LISTENER) { data ->
            data.writeStrongBinder(listener)
            data.writeInt(binderType)
            data.writeString(packageName)
        }
    }

    fun removeDreamCallSrvListener(listener: IBinder) {
        val target = pocApiEx ?: return
        transactUnit(target, DESCRIPTOR_POC_EX, TX_REMOVE_DREAM_CALL_SRV_LISTENER) { data ->
            data.writeStrongBinder(listener)
        }
    }

    fun setRegisterStatus(registered: Boolean) {
        val target = callApi ?: return
        transactUnit(target, DESCRIPTOR_CALL_API, TX_SET_REGISTER_STATUS) { data ->
            data.writeInt(if (registered) 1 else 0)
        }
    }

    fun getNBRssi(): Int {
        val target = callApi ?: return -1
        return transactInt(target, DESCRIPTOR_CALL_API, TX_GET_NB_RSSI, defaultValue = -1)
    }

    fun setPocContactName(contactName: String) {
        val target = callApi ?: return
        transactUnit(target, DESCRIPTOR_CALL_API, TX_SET_POC_CONTACT_NAME) { data ->
            data.writeString(contactName)
        }
    }

    fun setVoipStateWithPriority(inCall: Boolean, priority: Int, callType: Int) {
        val target = pocApiEx
        if (target != null) {
            transactUnit(target, DESCRIPTOR_POC_EX, TX_SET_VOIP_STATE_WITH_PRIORITY_EX) { data ->
                data.writeInt(if (inCall) 1 else 0)
                data.writeInt(priority)
                data.writeInt(callType)
            }
            return
        }
        val legacy = callApi ?: return
        transactUnit(legacy, DESCRIPTOR_CALL_API, TX_SET_VOIP_STATE_WITH_PRIORITY) { data ->
            data.writeInt(if (inCall) 1 else 0)
            data.writeInt(priority)
        }
    }

    fun setPocCallingContact(speaker: String, contact: String, callType: Int) {
        val target = pocApiEx ?: return
        transactUnit(target, DESCRIPTOR_POC_EX, TX_SET_POC_CALLING_CONTACT) { data ->
            data.writeString(speaker)
            data.writeString(contact)
            data.writeInt(callType)
        }
    }

    private fun transactBinder(target: IBinder, descriptor: String, code: Int): IBinder? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            target.transact(code, data, reply, 0)
            reply.readException()
            reply.readStrongBinder()
        } catch (t: Throwable) {
            Log.w(TAG, "transactBinder($descriptor#$code) failed: ${t.message}")
            null
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactUnit(target: IBinder, descriptor: String, code: Int, writeArgs: (Parcel) -> Unit) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(descriptor)
            writeArgs(data)
            target.transact(code, data, reply, 0)
            reply.readException()
        } catch (t: Throwable) {
            Log.w(TAG, "transactUnit($descriptor#$code) failed: ${t.message}")
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactBoolean(target: IBinder, descriptor: String, code: Int, writeArgs: (Parcel) -> Unit): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            writeArgs(data)
            target.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (t: Throwable) {
            Log.w(TAG, "transactBoolean($descriptor#$code) failed: ${t.message}")
            false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun transactInt(target: IBinder, descriptor: String, code: Int, defaultValue: Int): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            target.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (t: Throwable) {
            Log.w(TAG, "transactInt($descriptor#$code) failed: ${t.message}")
            defaultValue
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    companion object {
        private const val TAG = "HyteraPdc"
        private const val DESCRIPTOR_MANAGER = "com.dream.call.service.IDrmCallManagerService"
        private const val DESCRIPTOR_CALL_API = "com.dream.callapi.IDrmCallSrvApi"
        private const val DESCRIPTOR_POC_EX = "com.dream.callapi.IPocCallSrvApiEx"

        private const val TX_GET_DREAM_CALL_API = 3
        private const val TX_GET_POC_CALL_API_EX = 6

        private const val TX_GET_NB_RSSI = 45
        private const val TX_SET_REGISTER_STATUS = 49
        private const val TX_SET_POC_CONTACT_NAME = 51
        private const val TX_SET_VOIP_STATE_WITH_PRIORITY = 56

        private const val TX_SET_POC_CALLING_CONTACT = 1
        private const val TX_ADD_DREAM_CALL_SRV_LISTENER = 4
        private const val TX_REMOVE_DREAM_CALL_SRV_LISTENER = 5
        private const val TX_SET_CALL_LIB_VERSION_INFO = 6
        private const val TX_SET_VOIP_STATE_WITH_PRIORITY_EX = 8
    }
}

internal object HyteraChannelKnobDecoder {
    /**
     * `com.dream.callapi.IPocCallSrvListener.onChannelButtonChanged(boolean next)`:
     * non-zero (`true`) = next channel (+1), zero (`false`) = previous channel (-1).
     */
    fun stepFor(rawNext: Int): Int = if (rawNext != 0) 1 else -1
}

private class HyteraPocCallListenerStub(
    private val onRssi: (Int) -> Unit,
    private val onIncoming: () -> Unit,
    private val onCallEndCallback: () -> Unit,
    private val onPttChanged: (Boolean) -> Unit,
    private val onChannelButtonChanged: (Int) -> Unit,
    private val onTopButton: (Int) -> Unit,
    private val onExtraTopButton: (Int, Int) -> Unit,
) : Binder() {
    init {
        attachInterface(null, DESCRIPTOR)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == INTERFACE_TRANSACTION) {
            reply?.writeString(DESCRIPTOR)
            return true
        }
        return when (code) {
            TX_ON_RSSI_CHANGED -> {
                data.enforceInterface(DESCRIPTOR)
                val rssi = data.readInt()
                reply?.writeNoException()
                onRssi(rssi)
                true
            }
            TX_ON_INCOMING_CALL -> {
                data.enforceInterface(DESCRIPTOR)
                reply?.writeNoException()
                onIncoming()
                true
            }
            TX_ON_CALL_END -> {
                data.enforceInterface(DESCRIPTOR)
                reply?.writeNoException()
                onCallEndCallback()
                true
            }
            TX_ON_PTT -> {
                data.enforceInterface(DESCRIPTOR)
                val down = data.readInt() != 0
                reply?.writeNoException()
                onPttChanged(down)
                true
            }
            TX_ON_TOP_BUTTON -> {
                data.enforceInterface(DESCRIPTOR)
                val operation = data.readInt()
                reply?.writeNoException()
                onTopButton(operation)
                true
            }
            TX_ON_CHANNEL_BUTTON_CHANGED -> {
                data.enforceInterface(DESCRIPTOR)
                val step = HyteraChannelKnobDecoder.stepFor(data.readInt())
                reply?.writeNoException()
                onChannelButtonChanged(step)
                true
            }
            TX_ON_EXTRA_TOP_BUTTON -> {
                data.enforceInterface(DESCRIPTOR)
                val operation = data.readInt()
                val key = data.readInt()
                reply?.writeNoException()
                onExtraTopButton(operation, key)
                true
            }
            else -> super.onTransact(code, data, reply, flags)
        }
    }

    companion object {
        private const val DESCRIPTOR = "com.dream.callapi.IPocCallSrvListener"
        private const val TX_ON_RSSI_CHANGED = 1
        private const val TX_ON_INCOMING_CALL = 2
        private const val TX_ON_CALL_END = 3
        private const val TX_ON_PTT = 4
        private const val TX_ON_TOP_BUTTON = 5
        private const val TX_ON_CHANNEL_BUTTON_CHANGED = 6
        private const val TX_ON_EXTRA_TOP_BUTTON = 7
    }
}

/**
 * Hytera PDC680 / PDC690 hardware integration:
 * - Physical PTT capture via official `com.dream.call` (`TPCallService` / `IPocCallSrvListener.onPtt`)
 * - Rotary channel knob capture via `IPocCallSrvListener.onChannelButtonChanged(boolean next)`
 * - Built-in home screen card & top dot-matrix LCD call status sync via `setPocContactName`,
 *   `setVoipStateWithPriority`, and `setPocCallingContact` (`HRCPP_WB_LaunchCall` / `HRCPP_WB_Broadcast_CallStatus`).
 *
 * Completely no-op on ordinary Android devices where `com.dream.call` is absent.
 */
class HyteraPdcController private constructor(private val appContext: Context) {
    private val supported: Boolean = HyteraPdcDetector.isSupported(appContext)
    private val worker = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "hytera-pdc-bridge").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? =
        if (supported) appContext.getSystemService(AudioManager::class.java) else null
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    @Volatile private var displayStyle: HyteraPdcDisplayStyle = loadSavedDisplayStyle()
    private val _status = MutableStateFlow(HyteraPdcStatus(supported = supported, displayStyle = displayStyle))
    val status: StateFlow<HyteraPdcStatus> = _status.asStateFlow()

    @Volatile var onAudioRouteRefreshRequested: (() -> Unit)? = null
    @Volatile var suppressPocAudioStatus: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value && supported) {
                worker.execute {
                    val active = client
                    if (active != null && voipCallStateActive) {
                        BluetoothPttDiagLog.record("PDC", "setVoipState(false, IDLE) reason=suppress")
                        runCatching { active.setVoipStateWithPriority(false, 0, HyteraPdcCallPhase.IDLE.callType) }
                        voipCallStateActive = false
                    }
                    setPocAudioStatusLocked(active = false, force = true)
                }
            }
        }
    @Volatile private var started = false
    @Volatile private var bound = false
    private val serviceBoundToContext = AtomicBoolean(false)
    private val lifecycleGen = AtomicLong(0L)
    @Volatile private var appForeground = false
    @Volatile private var client: HyteraTpCallBinderClient? = null
    @Volatile private var latestSnapshot: CompanionSnapshot = CompanionSnapshot()
    @Volatile private var hardwarePttDown = false

    private var lastRegistered: Boolean? = null
    private var lastContactSent: String? = null
    private var lastSpeakerSent: String? = null
    private var lastPhaseSent: HyteraPdcCallPhase = HyteraPdcCallPhase.IDLE
    private var pocAudioStatusActive = false
    private var voipCallStateActive = false
    private var pendingIdleFuture: ScheduledFuture<*>? = null
    private val sideKeyReceiverRegistered = AtomicBoolean(false)
    @Volatile private var sk1LongPressFired = false
    private var sk1LongPressFuture: ScheduledFuture<*>? = null
    private val shortcutDedupLock = Any()
    private var lastShortcutTrigger: ShortcutTrigger? = null
    private var lastShortcutTriggerAtMs: Long = 0L

    private val dspKeyBridge = HyteraDspKeyBridge(appContext) { rawKey, rawOp ->
        // Skip noisy PTT press/release events (90/91/92) already handled via IPocCallSrvListener.onPtt
        if (rawKey !in setOf(90, 91, 92)) {
            val trigger = HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey, rawOp)
            Log.i(TAG, "PDC dsp.unsolKeyStatus: key=$rawKey op=$rawOp -> ${trigger?.displaySummary()}")
            BluetoothPttDiagLog.record("PDC", "dsp.unsolKeyStatus(key=$rawKey, op=$rawOp) -> ${trigger?.displaySummary() ?: "ignored"}")
            trigger?.let(::dispatchHardwareShortcutTrigger)
        }
    }

    private val sideKeyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                HyteraPdcSideKeyDecoder.ACTION_THIRDPARTY_DEFINE -> {
                    val rawKey = intent.getIntExtra("key", 0)
                    val rawOp = intent.getIntExtra("operation", -1)
                    val trigger = HyteraPdcSideKeyDecoder.decodeThirdPartyDefine(rawKey, rawOp)
                    Log.i(TAG, "PDC thirdpartyDefine: key=$rawKey op=$rawOp -> ${trigger?.displaySummary()}")
                    BluetoothPttDiagLog.record("PDC", "thirdpartyDefine(key=$rawKey, op=$rawOp) -> ${trigger?.displaySummary() ?: "ignored"}")
                    trigger?.let(::dispatchHardwareShortcutTrigger)
                }
                HyteraPdcSideKeyDecoder.ACTION_SIDE_KEY -> {
                    val keyCode = intent.getIntExtra("keyCode", 0)
                    val operator = intent.getIntExtra("operator", -1)
                    val trigger = HyteraPdcSideKeyDecoder.decodeSideKeyAction(keyCode, operator)
                    Log.i(TAG, "PDC side.key.action: keyCode=$keyCode op=$operator -> ${trigger?.displaySummary()}")
                    BluetoothPttDiagLog.record("PDC", "sideKey(code=$keyCode, op=$operator) -> ${trigger?.displaySummary() ?: "ignored"}")
                    trigger?.let(::dispatchHardwareShortcutTrigger)
                }
                HyteraPdcSideKeyDecoder.ACTION_SK1_DOWN -> {
                    BluetoothPttDiagLog.record("PDC", "sk1_down")
                    worker.execute {
                        sk1LongPressFuture?.cancel(false)
                        sk1LongPressFired = false
                        sk1LongPressFuture = worker.schedule({
                            sk1LongPressFired = true
                            sk1LongPressFuture = null
                            BluetoothPttDiagLog.record("PDC", "sk1 -> LONG")
                            dispatchHardwareShortcutTrigger(
                                ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.SK1, ShortcutPressType.LONG),
                            )
                        }, SK1_LONG_PRESS_MS, TimeUnit.MILLISECONDS)
                    }
                }
                HyteraPdcSideKeyDecoder.ACTION_SK1_UP -> {
                    BluetoothPttDiagLog.record("PDC", "sk1_up")
                    worker.execute {
                        val pending = sk1LongPressFuture
                        sk1LongPressFuture = null
                        pending?.cancel(false)
                        if (!sk1LongPressFired) {
                            BluetoothPttDiagLog.record("PDC", "sk1 -> SHORT")
                            dispatchHardwareShortcutTrigger(
                                ShortcutTrigger.forHyteraPdcKey(HyteraPdcKey.SK1, ShortcutPressType.SHORT),
                            )
                        }
                        sk1LongPressFired = false
                    }
                }
            }
        }
    }

    private val listener = HyteraPocCallListenerStub(
        onRssi = { rssi ->
            Log.d(TAG, "onRssiChanged=$rssi")
            _status.value = _status.value.copy(nbRssi = rssi)
        },
        onIncoming = {
            Log.d(TAG, "onIncomingCall (NB/phone interruption)")
            if (hardwarePttDown || latestSnapshot.isTransmitting) {
                hardwarePttDown = false
                dispatchHardwarePtt(false)
            }
        },
        onCallEndCallback = {
            Log.d(TAG, "onCallEnd (NB/phone ended)")
        },
        onPttChanged = { down ->
            Log.i(TAG, "Physical PTT event: down=$down")
            hardwarePttDown = down
            dispatchHardwarePtt(down)
        },
        onChannelButtonChanged = { step ->
            Log.i(TAG, "Physical channel knob event: step=$step")
            BluetoothPttDiagLog.record("PDC", "onChannelButtonChanged(step=$step)")
            dispatchHardwareChannelStep(step)
        },
        onTopButton = { operation ->
            Log.i(TAG, "Physical top button event: op=$operation")
            BluetoothPttDiagLog.record("PDC", "onTopButton(op=$operation)")
            HyteraTopButtonDecoder.decodeTopButton(operation)?.let(::dispatchHardwareShortcutTrigger)
        },
        onExtraTopButton = { operation, key ->
            Log.i(TAG, "Physical extra top button event: op=$operation key=$key")
            BluetoothPttDiagLog.record("PDC", "onExtraTopButton(op=$operation, key=$key)")
            HyteraTopButtonDecoder.decodeExtraTopButton(operation, key)?.let(::dispatchHardwareShortcutTrigger)
        },
    )

    private val bindRunnable = Runnable {
        if (started && !bound) bindInternal()
    }

    private val rebindRunnable = Runnable {
        if (started && !bound) bindInternal()
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) return
            val connectGen = lifecycleGen.get()
            worker.execute {
                val binderClient = HyteraTpCallBinderClient(service)
                if (!started || connectGen != lifecycleGen.get()) {
                    Log.i(TAG, "TPCallService connected after stop(); tearing down immediately")
                    if (binderClient.isReady) {
                        teardownRemoteDisplayLocked(binderClient)
                    }
                    setPocAudioStatusLocked(active = false, force = true)
                    bound = false
                    client = null
                    mainHandler.post {
                        if (!started) unbindContextServiceIfNeeded()
                    }
                    return@execute
                }
                if (!binderClient.isReady) {
                    Log.w(TAG, "TPCallService connected but APIs unavailable")
                    return@execute
                }
                client = binderClient
                bound = true
                lastRegistered = null
                lastContactSent = null
                lastSpeakerSent = null
                lastPhaseSent = HyteraPdcCallPhase.IDLE
                binderClient.setCallLibVersionInfo(1, "nrl-pulse")
                val added = binderClient.addDreamCallSrvListener(listener, BINDER_TYPE_THIRD_PARTY_APP, appContext.packageName)
                val rssi = binderClient.getNBRssi()
                Log.i(TAG, "Connected to TPCallService: listenerAdded=$added nbRssi=$rssi")
                _status.value = _status.value.copy(serviceBound = true, nbRssi = rssi)
                applySnapshotLocked(latestSnapshot)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "TPCallService disconnected")
            bound = false
            client = null
            worker.execute {
                cancelPendingIdleLocked()
                setPocAudioStatusLocked(active = false, force = true)
            }
            _status.value = _status.value.copy(serviceBound = false, registered = false, inCall = false)
            if (hardwarePttDown) {
                hardwarePttDown = false
                dispatchHardwarePtt(false)
            }
            if (started) {
                mainHandler.removeCallbacks(rebindRunnable)
                mainHandler.postDelayed(rebindRunnable, REBIND_DELAY_MS)
            }
        }
    }

    fun isSupported(): Boolean = supported

    fun getDisplayStyle(): HyteraPdcDisplayStyle = displayStyle

    fun setDisplayStyle(style: HyteraPdcDisplayStyle) {
        if (displayStyle == style) return
        displayStyle = style
        runCatching { prefs.edit().putString(KEY_DISPLAY_STYLE, style.name).apply() }
        _status.value = _status.value.copy(displayStyle = style)
        if (!supported || !started) return
        val gen = lifecycleGen.get()
        worker.execute {
            if (!started || gen != lifecycleGen.get()) return@execute
            lastContactSent = null
            applySnapshotLocked(latestSnapshot)
        }
    }

    private fun loadSavedDisplayStyle(): HyteraPdcDisplayStyle {
        val raw = runCatching { prefs.getString(KEY_DISPLAY_STYLE, null) }.getOrNull()
        return raw?.let { name -> runCatching { HyteraPdcDisplayStyle.valueOf(name) }.getOrNull() }
            ?: HyteraPdcDisplayStyle.COMPACT
    }

    fun start() {
        if (!supported) return
        if (started) return
        started = true
        registerSideKeyReceiverIfNeeded()
        worker.execute {
            if (!started) return@execute
            val dspOk = dspKeyBridge.start()
            _status.value = _status.value.copy(dspKeyConnected = dspOk)
        }
        mainHandler.removeCallbacks(rebindRunnable)
        mainHandler.removeCallbacks(bindRunnable)
        mainHandler.post(bindRunnable)
    }

    fun setAppForeground(foreground: Boolean) {
        if (!supported) return
        if (foreground && !started) start()
        val gen = lifecycleGen.get()
        appForeground = foreground
        if (!foreground && !started) return
        worker.execute {
            if (!started || gen != lifecycleGen.get()) return@execute
            applySnapshotLocked(latestSnapshot)
        }
    }

    fun updateSnapshot(snapshot: CompanionSnapshot) {
        if (!supported) return
        val gen = lifecycleGen.get()
        if (!started) return
        worker.execute {
            if (!started || gen != lifecycleGen.get()) return@execute
            if (!HyteraPdcSnapshotPolicy.shouldAccept(snapshot, latestSnapshot)) {
                Log.d(TAG, "Ignoring stale snapshot updatedAt=${snapshot.updatedAt} < ${latestSnapshot.updatedAt}")
                return@execute
            }
            latestSnapshot = snapshot
            applySnapshotLocked(snapshot)
        }
    }

    fun stop() {
        stopInternal(awaitTimeoutMs = 0L)
    }

    /**
     * Stops Hytera PDC hardware/display integration and waits up to [timeoutMs] for the Binder
     * teardown (`setVoipStateWithPriority(false)`, `setPocCallingContact("", "", -1)`,
     * `setPocContactName("")`, `setRegisterStatus(false)`, `removeDreamCallSrvListener`) and
     * `unbindService` to complete before exiting the app.
     */
    fun stopAndAwait(timeoutMs: Long = STOP_AWAIT_TIMEOUT_MS) {
        stopInternal(awaitTimeoutMs = timeoutMs.coerceAtLeast(1L))
    }

    private fun stopInternal(awaitTimeoutMs: Long) {
        if (!supported) return
        val stopGen = lifecycleGen.incrementAndGet()
        started = false
        appForeground = false
        hardwarePttDown = false
        unregisterSideKeyReceiverIfNeeded()
        mainHandler.removeCallbacks(rebindRunnable)
        mainHandler.removeCallbacks(bindRunnable)
        val future = worker.submit {
            if (stopGen != lifecycleGen.get()) return@submit
            dspKeyBridge.stop()
            sk1LongPressFuture?.cancel(false)
            sk1LongPressFuture = null
            sk1LongPressFired = false
            cancelPendingIdleLocked()
            latestSnapshot = CompanionSnapshot(
                connection = CompanionConnection.DISCONNECTED,
                updatedAt = System.currentTimeMillis(),
            )
            val active = client
            if (active != null) {
                teardownRemoteDisplayLocked(active)
            }
            setPocAudioStatusLocked(active = false, force = true)
            client = null
            bound = false
            lastRegistered = null
            lastContactSent = null
            lastSpeakerSent = null
            lastPhaseSent = HyteraPdcCallPhase.IDLE
            voipCallStateActive = false
            _status.value = HyteraPdcStatus(supported = true)
            if (awaitTimeoutMs <= 0L) {
                mainHandler.post {
                    if (!started && stopGen == lifecycleGen.get()) {
                        unbindContextServiceIfNeeded()
                    }
                }
            }
        }
        if (awaitTimeoutMs > 0L) {
            runCatching { future.get(awaitTimeoutMs, TimeUnit.MILLISECONDS) }
                .onFailure { err -> Log.w(TAG, "stopAndAwait timed out or interrupted: ${err.message}") }
            if (!started && stopGen == lifecycleGen.get()) {
                unbindContextServiceIfNeeded()
            }
        }
    }

    private fun teardownRemoteDisplayLocked(active: HyteraTpCallBinderClient) {
        runCatching { active.setVoipStateWithPriority(false, 0, HyteraPdcCallPhase.IDLE.callType) }
        runCatching { active.setPocCallingContact("", "", HyteraPdcCallPhase.IDLE.callType) }
        runCatching { active.setPocContactName("") }
        runCatching { active.setRegisterStatus(false) }
        runCatching { active.removeDreamCallSrvListener(listener) }
    }

    private fun unbindContextServiceIfNeeded() {
        if (serviceBoundToContext.compareAndSet(true, false)) {
            runCatching { appContext.unbindService(connection) }
                .onFailure { err -> Log.w(TAG, "unbindService(TPCallService) failed: ${err.message}") }
        }
    }

    private fun registerSideKeyReceiverIfNeeded() {
        if (!sideKeyReceiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(HyteraPdcSideKeyDecoder.ACTION_THIRDPARTY_DEFINE)
            addAction(HyteraPdcSideKeyDecoder.ACTION_SIDE_KEY)
            addAction(HyteraPdcSideKeyDecoder.ACTION_SK1_DOWN)
            addAction(HyteraPdcSideKeyDecoder.ACTION_SK1_UP)
        }
        runCatching {
            ContextCompat.registerReceiver(appContext, sideKeyReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { err ->
            sideKeyReceiverRegistered.set(false)
            Log.w(TAG, "registerReceiver(sideKeyReceiver) failed: ${err.message}")
        }
    }

    private fun unregisterSideKeyReceiverIfNeeded() {
        if (sideKeyReceiverRegistered.compareAndSet(true, false)) {
            runCatching { appContext.unregisterReceiver(sideKeyReceiver) }
                .onFailure { err -> Log.w(TAG, "unregisterReceiver(sideKeyReceiver) failed: ${err.message}") }
        }
    }

    private fun bindInternal() {
        if (!supported || !started || bound) return
        val intent = Intent(HyteraPdcDetector.SERVICE_ACTION).setPackage(HyteraPdcDetector.SERVICE_PACKAGE)
        val ok = runCatching {
            appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }.onFailure { err ->
            Log.w(TAG, "bindService(TPCallService) failed: ${err.message}")
        }.getOrDefault(false)
        if (ok) {
            serviceBoundToContext.set(true)
            if (!started) {
                unbindContextServiceIfNeeded()
            }
        } else if (started) {
            mainHandler.removeCallbacks(rebindRunnable)
            mainHandler.postDelayed(rebindRunnable, REBIND_DELAY_MS)
        }
    }

    private fun applySnapshotLocked(snapshot: CompanionSnapshot) {
        val active = client ?: return
        val shouldRegister = appForeground || snapshot.connection != CompanionConnection.DISCONNECTED
        if (!shouldRegister) {
            cancelPendingIdleLocked()
            if (lastPhaseSent != HyteraPdcCallPhase.IDLE || pocAudioStatusActive || voipCallStateActive) {
                active.setVoipStateWithPriority(false, 0, HyteraPdcCallPhase.IDLE.callType)
                voipCallStateActive = false
                active.setPocCallingContact("", "", HyteraPdcCallPhase.IDLE.callType)
                setPocAudioStatusLocked(active = false, force = true)
                lastPhaseSent = HyteraPdcCallPhase.IDLE
                lastSpeakerSent = ""
            }
            if (lastContactSent != "") {
                active.setPocContactName("")
                lastContactSent = ""
            }
            if (lastRegistered != false) {
                active.setRegisterStatus(false)
                lastRegistered = false
                val rssi = active.getNBRssi()
                _status.value = _status.value.copy(registered = false, nbRssi = rssi)
            }
            _status.value = _status.value.copy(
                lastContact = "",
                lastSpeaker = "",
                inCall = false,
            )
            return
        }

        if (lastRegistered != true) {
            active.setRegisterStatus(true)
            lastRegistered = true
            val rssi = active.getNBRssi()
            _status.value = _status.value.copy(registered = true, nbRssi = rssi)
        }

        val contact = HyteraPdcDisplayFormatter.contactName(snapshot, displayStyle)
        val phase = HyteraPdcDisplayFormatter.phase(snapshot)
        val speaker = HyteraPdcDisplayFormatter.speakerName(snapshot)

        val contactChanged = contact != lastContactSent
        if (contactChanged) {
            active.setPocContactName(contact)
            lastContactSent = contact
        }

        when (phase) {
            HyteraPdcCallPhase.IDLE -> {
                if (lastPhaseSent != HyteraPdcCallPhase.IDLE) {
                    if (lastPhaseSent == HyteraPdcCallPhase.TX) {
                        // Hold poc_status briefly after TX release so an immediately resuming
                        // incoming DMR/NRL/FMO stream transitions cleanly TX -> RX without
                        // thrashing poc_status=off -> halfduplex and muting the speaker PA.
                        scheduleIdleTeardownLocked(contact)
                    } else {
                        completeIdleTeardownLocked(active, contact)
                    }
                }
            }
            HyteraPdcCallPhase.TX, HyteraPdcCallPhase.RX -> {
                cancelPendingIdleLocked()
                val enteringCall = lastPhaseSent == HyteraPdcCallPhase.IDLE
                val phaseChanged = phase != lastPhaseSent
                if (!suppressPocAudioStatus) {
                    if (enteringCall || !pocAudioStatusActive) {
                        setPocAudioStatusLocked(true)
                    }
                    if (enteringCall || phaseChanged || !voipCallStateActive) {
                        BluetoothPttDiagLog.record("PDC", "setVoipState(true, type=${phase.callType}) suppressPoc=false")
                        active.setVoipStateWithPriority(true, PRIORITY_NORMAL, phase.callType)
                        voipCallStateActive = true
                    }
                } else {
                    if (voipCallStateActive) {
                        BluetoothPttDiagLog.record("PDC", "setVoipState(false, IDLE) reason=suppress")
                        active.setVoipStateWithPriority(false, 0, HyteraPdcCallPhase.IDLE.callType)
                        voipCallStateActive = false
                    }
                    if (pocAudioStatusActive) {
                        setPocAudioStatusLocked(false)
                    }
                }
                if (enteringCall || phaseChanged || speaker != lastSpeakerSent || contactChanged) {
                    active.setPocCallingContact(speaker, contact, phase.callType)
                    lastPhaseSent = phase
                    lastSpeakerSent = speaker
                }
                if (phase == HyteraPdcCallPhase.RX && (enteringCall || phaseChanged) && !suppressPocAudioStatus) {
                    onAudioRouteRefreshRequested?.invoke()
                }
            }
        }

        _status.value = _status.value.copy(
            lastContact = contact,
            lastSpeaker = speaker,
            inCall = phase != HyteraPdcCallPhase.IDLE,
        )
    }

    private fun cancelPendingIdleLocked() {
        pendingIdleFuture?.cancel(false)
        pendingIdleFuture = null
    }

    private fun scheduleIdleTeardownLocked(contact: String) {
        cancelPendingIdleLocked()
        pendingIdleFuture = worker.schedule({
            pendingIdleFuture = null
            val active = client ?: return@schedule
            val currentShouldRegister = appForeground || latestSnapshot.connection != CompanionConnection.DISCONNECTED
            val currentPhase = if (currentShouldRegister) HyteraPdcDisplayFormatter.phase(latestSnapshot) else HyteraPdcCallPhase.IDLE
            if (currentPhase == HyteraPdcCallPhase.IDLE && lastPhaseSent != HyteraPdcCallPhase.IDLE) {
                completeIdleTeardownLocked(active, if (currentShouldRegister) HyteraPdcDisplayFormatter.contactName(latestSnapshot, displayStyle) else contact)
            }
        }, TX_IDLE_GRACE_MS, TimeUnit.MILLISECONDS)
    }

    private fun completeIdleTeardownLocked(active: HyteraTpCallBinderClient, contact: String) {
        cancelPendingIdleLocked()
        val wasTx = lastPhaseSent == HyteraPdcCallPhase.TX
        if (voipCallStateActive) {
            BluetoothPttDiagLog.record("PDC", "setVoipState(false, IDLE) wasTx=$wasTx")
            active.setVoipStateWithPriority(false, 0, HyteraPdcCallPhase.IDLE.callType)
            voipCallStateActive = false
        }
        setPocAudioStatusLocked(false)
        lastPhaseSent = HyteraPdcCallPhase.IDLE
        lastSpeakerSent = ""
        if (contact.isNotEmpty()) {
            active.setPocContactName(contact)
        }
        _status.value = _status.value.copy(
            lastContact = contact,
            lastSpeaker = "",
            inCall = false,
        )
        if (wasTx && !suppressPocAudioStatus) {
            onAudioRouteRefreshRequested?.invoke()
        }
    }

    private fun setPocAudioStatusLocked(active: Boolean, force: Boolean = false) {
        if (!supported) return
        val effectiveActive = active && !suppressPocAudioStatus
        if (!force && pocAudioStatusActive == effectiveActive) return
        val am = audioManager ?: return
        val param = if (effectiveActive) "poc_status=halfduplex" else "poc_status=off"
        runCatching {
            am.setParameters(param)
            pocAudioStatusActive = effectiveActive
            BluetoothPttDiagLog.record("PDC", "setParameters($param) suppress=$suppressPocAudioStatus")
            Log.d(TAG, "AudioManager.setParameters($param)")
        }.onFailure { err ->
            Log.w(TAG, "AudioManager.setParameters($param) failed: ${err.message}")
        }
    }

    private fun dispatchHardwarePtt(down: Boolean) {
        if (down && ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Physical PTT ignored: RECORD_AUDIO not granted")
            return
        }
        if (SystemPttBus.subscriptionCount.value > 0) {
            SystemPttBus.actions.tryEmit(down)
        } else if (down) {
            SessionRestoreBus.requests.tryEmit(true)
        }
    }

    private fun dispatchHardwareChannelStep(step: Int) {
        if (step == 0) return
        if (SystemChannelBus.subscriptionCount.value > 0) {
            SystemChannelBus.steps.tryEmit(step)
        }
    }

    private fun dispatchHardwareShortcutTrigger(trigger: ShortcutTrigger) {
        val now = android.os.SystemClock.elapsedRealtime()
        val duplicate = synchronized(shortcutDedupLock) {
            val prev = lastShortcutTrigger
            if (prev != null && prev.sameTriggerAs(trigger) && now - lastShortcutTriggerAtMs < SHORTCUT_DEDUP_MS) {
                true
            } else {
                lastShortcutTrigger = trigger
                lastShortcutTriggerAtMs = now
                false
            }
        }
        if (duplicate) return
        if (SystemShortcutBus.subscriptionCount.value > 0) {
            SystemShortcutBus.triggers.tryEmit(trigger)
        }
    }

    companion object {
        private const val TAG = "HyteraPdc"
        private const val BINDER_TYPE_THIRD_PARTY_APP = 1
        private const val PRIORITY_NORMAL = 0
        private const val REBIND_DELAY_MS = 3_000L
        private const val TX_IDLE_GRACE_MS = 350L
        private const val STOP_AWAIT_TIMEOUT_MS = 800L
        private const val SK1_LONG_PRESS_MS = 600L
        private const val SHORTCUT_DEDUP_MS = 250L
        private const val PREFS_NAME = "hytera_pdc_prefs"
        private const val KEY_DISPLAY_STYLE = "display_style"

        @Volatile private var instance: HyteraPdcController? = null

        fun getInstance(context: Context): HyteraPdcController =
            instance ?: synchronized(this) {
                instance ?: HyteraPdcController(context.applicationContext).also { instance = it }
            }
    }
}
