package com.nrlptt.pttapp

import android.app.Application
import androidx.room.Room
import com.nrlptt.pttapp.audio.AndroidAudioEngine
import com.nrlptt.pttapp.auth.OidcAuthManager
import com.nrlptt.pttapp.network.CallsMonitorClient
import com.nrlptt.pttapp.network.fmo.FmoActivationClient
import com.nrlptt.pttapp.network.fmo.FmoActivationFlow
import com.nrlptt.pttapp.network.fmo.FmoAuthenticationStore
import com.nrlptt.pttapp.network.fmo.SharedPreferencesFmoAuthPreferences
import com.nrlptt.pttapp.network.radioid.RadioIdDatabase
import com.nrlptt.pttapp.network.radioid.SharedPreferencesRadioIdSourceStore
import com.nrlptt.pttapp.security.KeystoreAesGcmSecretStore
import com.nrlptt.pttapp.security.fmo.FmoCertificateStore
import com.nrlptt.pttapp.security.fmo.KeystoreFmoSecretStorage
import com.nrlptt.pttapp.audio.AudioPlaybackSettings
import com.nrlptt.pttapp.audio.AudioRouteController
import com.nrlptt.pttapp.audio.SharedPreferencesAudioMixerSettings
import com.nrlptt.pttapp.audio.SystemVolumeController
import com.nrlptt.pttapp.audio.speech.FileTranscriptStore
import com.nrlptt.pttapp.audio.speech.SpeechModelManager
import com.nrlptt.pttapp.audio.speech.TranscriptionRepository
import com.nrlptt.pttapp.audio.speech.VoskSpeechTranscriber
import com.nrlptt.pttapp.platform.push.FcmTokenBus
import com.nrlptt.pttapp.platform.push.FcmTokenStore
import com.nrlptt.pttapp.platform.push.SessionRestoreBus
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import org.osmdroid.config.Configuration

class NrlApplication : Application() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(LocaleController.wrap(base))
    }
    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
            android.util.Log.e("NrlApplication", "Uncaught coroutine error", throwable)
        },
    )
    private var sharedMainViewModel: MainViewModel? = null
    val mainViewModel: MainViewModel
        get() = synchronized(this) {
            val existing = sharedMainViewModel
            if (existing != null && !existing.isShutdown) existing
            else MainViewModel(this).also { sharedMainViewModel = it }
        }
    fun releaseMainViewModelIfIdle() {
        val toClose = synchronized(this) {
            val existing = sharedMainViewModel ?: return
            val status = existing.state.value.connectionStatus
            if (status != com.nrlptt.pttapp.model.ConnectionStatus.CONNECTED &&
                status != com.nrlptt.pttapp.model.ConnectionStatus.CONNECTING
            ) {
                sharedMainViewModel = null
                existing
            } else null
        }
        toClose?.shutdown()
    }
    fun shutdownMainViewModel() {
        val toClose = synchronized(this) {
            val existing = sharedMainViewModel ?: return
            sharedMainViewModel = null
            existing
        }
        toClose.shutdown()
    }
    internal fun onViewModelCleared(viewModel: MainViewModel) {
        synchronized(this) {
            if (sharedMainViewModel === viewModel) sharedMainViewModel = null
        }
    }
    val audioSettings by lazy { AudioPlaybackSettings(SharedPreferencesAudioMixerSettings(this)) }
    val database by lazy {
        Room.databaseBuilder(this, com.nrlptt.pttapp.database.NrlDatabase::class.java, "nrl.db")
            .addMigrations(
                com.nrlptt.pttapp.database.MIGRATION_1_2,
                com.nrlptt.pttapp.database.MIGRATION_2_3,
            )
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
    }
    val audioEngine by lazy {
        AndroidAudioEngine(
            this,
            onDiagLog = { com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.record("ENGINE", it) },
        )
    }
    val audioRoutes by lazy {
        AudioRouteController(
            context = this,
            settings = audioSettings,
            onChanged = { route ->
                val isBtRoute = route.type == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_HFP ||
                    route.type == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_A2DP ||
                    route.type == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_BLE_AUDIO ||
                    route.type == com.nrlptt.pttapp.audio.AudioOutputRoute.BLUETOOTH_HEARING_AID
                com.nrlptt.pttapp.platform.push.HyteraPdcController.getInstance(this).suppressPocAudioStatus = isBtRoute
            },
            onOutputDeviceChanged = { device, useMediaStream ->
                audioEngine.setPreferredOutputDevice(device, useMediaStream)
                val isBtDevice = device?.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    device?.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (android.os.Build.VERSION.SDK_INT >= 31 && (
                        device?.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            device?.type == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER
                        )) ||
                    (android.os.Build.VERSION.SDK_INT >= 28 && device?.type == android.media.AudioDeviceInfo.TYPE_HEARING_AID)
                com.nrlptt.pttapp.platform.push.HyteraPdcController.getInstance(this).suppressPocAudioStatus = isBtDevice
            },
            onInputDeviceChanged = { device ->
                audioEngine.setPreferredInputDevice(device)
            },
            onMediaModeEntered = {
                com.nrlptt.pttapp.platform.push.BluetoothPttController.getInstance(this).refreshMediaSession()
            },
            onScoPlaybackReady = {
                runCatching { audioEngine.recoverPlayback() }
                runCatching { com.nrlptt.pttapp.platform.push.BluetoothPttController.getInstance(this).playA2dpWakePulse() }
            },
            onDiagLog = { com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.record("ROUTE", it) },
        ).apply {
            ensureApplied()
            registerDeviceCallback { refresh() }
        }
    }
    val systemVolume by lazy { SystemVolumeController(this) }
    val speechModels by lazy { SpeechModelManager(this) }
    val oidc by lazy { OidcAuthManager(this, KeystoreAesGcmSecretStore(this)) }
    val callsMonitor by lazy { CallsMonitorClient() }
    val radioIds by lazy {
        RadioIdDatabase(File(filesDir, "RadioID"), sourceStore = SharedPreferencesRadioIdSourceStore(this))
    }
    val fmoSecretStore by lazy { KeystoreAesGcmSecretStore(this) }
    val fmoCertificateStore by lazy {
        FmoCertificateStore(File(filesDir, "FMO/Certificates"), KeystoreFmoSecretStorage(fmoSecretStore))
    }
    val fmoAuthentication by lazy {
        FmoAuthenticationStore(
            KeystoreFmoSecretStorage(fmoSecretStore, "fmo/auth", "token"),
            SharedPreferencesFmoAuthPreferences(this),
        )
    }
    val fmoActivationClient by lazy {
        FmoActivationClient(
            fmoCertificateStore,
            KeystoreFmoSecretStorage(fmoSecretStore, "fmo/deviceId", "id"),
            onApiTokenIssued = { issuer, token -> saveHamIdDeviceToken(issuer, token) },
        )
    }

    fun loadHamIdDeviceToken(issuer: String): String? = runCatching {
        fmoSecretStore.get(HAMID_DEVICE_TOKEN_NAMESPACE, normalizeIssuerKey(issuer))
            ?.toString(Charsets.UTF_8)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
    }.getOrNull()

    fun saveHamIdDeviceToken(issuer: String, token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        runCatching {
            fmoSecretStore.put(HAMID_DEVICE_TOKEN_NAMESPACE, normalizeIssuerKey(issuer), trimmed.toByteArray(Charsets.UTF_8))
        }
    }

    fun clearHamIdDeviceToken(issuer: String) {
        runCatching {
            fmoSecretStore.delete(HAMID_DEVICE_TOKEN_NAMESPACE, normalizeIssuerKey(issuer))
        }
    }

    private fun normalizeIssuerKey(issuer: String): String =
        issuer.trim().trimEnd('/').lowercase(java.util.Locale.ROOT)
            .ifBlank { com.nrlptt.pttapp.network.fmo.FmoActivation.DEFAULT_BASE_URL }

    companion object {
        private const val HAMID_DEVICE_TOKEN_NAMESPACE = "hamid/deviceToken"

        @Volatile
        private var osmdroidConfigured = false

        fun ensureOsmdroidConfigured(context: android.content.Context) {
            if (osmdroidConfigured) return
            synchronized(this) {
                if (osmdroidConfigured) return
                runCatching {
                    val app = context.applicationContext
                    val config = Configuration.getInstance()
                    config.load(app, app.getSharedPreferences("osmdroid", MODE_PRIVATE))
                    config.userAgentValue = app.packageName
                    val baseDir = File(app.cacheDir, "osmdroid").apply { mkdirs() }
                    config.osmdroidBasePath = baseDir
                    config.osmdroidTileCache = File(baseDir, "tiles").apply { mkdirs() }
                    osmdroidConfigured = true
                }.onFailure {
                    android.util.Log.w("NrlApplication", "Failed to initialize osmdroid configuration", it)
                }
            }
        }
    }
    val fmoActivationFlow by lazy {
        FmoActivationFlow(fmoAuthentication) { token ->
            fmoActivationClient.activate(
                token = token,
                nowSeconds = System.currentTimeMillis() / 1000,
                firmwareVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0",
            )
        }
    }
    val transcriptions by lazy {
        TranscriptionRepository(
            modelResolver = { language ->
                if (!speechModels.isReady(language)) throw com.nrlptt.pttapp.audio.speech.SpeechModelMissingException(language)
                speechModels.modelDirectory(language)
            },
            factory = { _, directory -> VoskSpeechTranscriber(directory) },
            store = FileTranscriptStore(File(filesDir, "transcripts")),
        )
    }

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        applicationScope.launch(Dispatchers.IO) {
            ensureOsmdroidConfigured(this@NrlApplication)
            runCatching {
                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                    FcmTokenStore(this@NrlApplication).token = token
                    FcmTokenBus.tokens.tryEmit(token)
                }
            }
        }
        applicationScope.launch {
            SessionRestoreBus.requests.collect { request ->
                runCatching {
                    if (request == false) {
                        synchronized(this@NrlApplication) { sharedMainViewModel }
                            ?.takeUnless { it.isShutdown }
                            ?.handleSystemPttRequest(false)
                        return@runCatching
                    }
                    if (request == null) {
                        val connection = com.nrlptt.pttapp.widget.SnapshotStore(this@NrlApplication).load().connection
                        if (connection != com.nrlptt.pttapp.model.CompanionConnection.CONNECTED &&
                            connection != com.nrlptt.pttapp.model.CompanionConnection.CONNECTING
                        ) {
                            return@runCatching
                        }
                    }
                    val controller = mainViewModel
                    if (request != null) controller.handleSystemPttRequest(request)
                }.onFailure { android.util.Log.e("NrlApplication", "SessionRestoreBus handler failed", it) }
            }
        }
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = buildString {
                    appendLine("time=${System.currentTimeMillis()} sdk=${android.os.Build.VERSION.SDK_INT} abi=${android.os.Build.SUPPORTED_ABIS.joinToString()} device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    appendLine("thread=${thread.name}")
                    appendLine(android.util.Log.getStackTraceString(throwable))
                }
                android.util.Log.e("NrlCrash", report)
                File(filesDir, "last_crash.txt").writeText(report)
                getExternalFilesDir(null)?.let { dir -> File(dir, "last_crash.txt").writeText(report) }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
