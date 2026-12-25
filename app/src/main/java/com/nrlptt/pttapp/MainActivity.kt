package com.nrlptt.pttapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.KeyEvent
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import com.nrlptt.pttapp.model.AppThemeMode
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.WidgetActionValidator
import com.nrlptt.pttapp.platform.push.BluetoothPttController
import com.nrlptt.pttapp.platform.push.HyteraPdcController
import com.nrlptt.pttapp.platform.push.PttSessionService
import com.nrlptt.pttapp.widget.CompanionActionReceiver
import com.nrlptt.pttapp.widget.SnapshotStore
import com.nrlptt.pttapp.ui.FoldPosture
import com.nrlptt.pttapp.ui.NrlApp
import com.nrlptt.pttapp.ui.theme.NrlTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleController.wrap(newBase))
    }
    private val viewModel: MainViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                (application as NrlApplication).mainViewModel as T
        }
    }
    private var pendingPtt = false
    private var foldPosture by mutableStateOf(FoldPosture())

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val micGranted = result[Manifest.permission.RECORD_AUDIO]
        if (micGranted == true) {
            viewModel.onMicrophonePermissionGranted()
            if (pendingPtt) viewModel.dispatch(AppAction.PttDown)
        } else if (micGranted == false && pendingPtt) {
            viewModel.onMicrophonePermissionDenied()
        }
        pendingPtt = false
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            startLocationUpdates()
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            (result[Manifest.permission.BLUETOOTH_CONNECT] == true || result[Manifest.permission.BLUETOOTH_SCAN] == true) &&
            viewModel.state.value.isLearningPttKey
        ) {
            BluetoothPttController.getInstance(this).setLearning(
                enabled = true,
                ignoreMediaKeys = viewModel.state.value.isLearningBluetoothDirect,
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_NRL)
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                runCatching {
                    WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity).collect { info ->
                        val feature = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        foldPosture = if (feature == null) {
                            FoldPosture()
                        } else {
                            FoldPosture(
                                bounds = feature.bounds,
                                isVertical = feature.orientation == FoldingFeature.Orientation.VERTICAL,
                                isHorizontal = feature.orientation == FoldingFeature.Orientation.HORIZONTAL,
                                isHalfOpened = feature.state == FoldingFeature.State.HALF_OPENED,
                                isSeparating = feature.isSeparating,
                            )
                        }
                    }
                }
            }
        }
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val context = LocalContext.current
            var locationRequested by remember { mutableStateOf(false) }
            LaunchedEffect(state.selectedTab) {
                if (state.selectedTab == AppTab.LOCATION && !locationRequested) {
                    locationRequested = true
                    val hasLocationPermission =
                        ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                            ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (hasLocationPermission) locateOnce()
                    else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
            DisposableEffect(state.locationSharing, state.locationSettings.trackingEnabled) {
                if (state.locationSharing || state.locationSettings.trackingEnabled) startLocationUpdates() else stopLocationUpdates()
                onDispose { stopLocationUpdates() }
            }
            val isDark = when (state.appThemeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            SideEffect {
                runCatching {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                    )
                }
            }
            NrlTheme(darkTheme = isDark) {
                NrlApp(
                    state = state,
                    foldingBounds = foldPosture.bounds,
                    foldPosture = foldPosture,
                    onExitApp = { exitApp() },
                ) { action ->
                    if (action == AppAction.PttDown && ActivityCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        pendingPtt = true
                        val permissions = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            arrayOf(Manifest.permission.RECORD_AUDIO)
                        }
                        permissionLauncher.launch(permissions)
                    } else {
                        if ((action == AppAction.StartPttKeyLearning || action == AppAction.StartBluetoothDirectPttLearning) &&
                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                        ) {
                            val missingBt = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
                                .filter { ActivityCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                            if (missingBt.isNotEmpty()) {
                                permissionLauncher.launch(missingBt.toTypedArray())
                            }
                        }
                        viewModel.dispatch(action)
                    }
                }
            }
        }
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        viewModel.onAppBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) (application as NrlApplication).releaseMainViewModelIfIdle()
        super.onDestroy()
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val state = viewModel.state.value
        if (event.repeatCount == 0 && event.keyCode !in setOf(
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_APP_SWITCH,
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_POWER,
            )
        ) {
            com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.record(
                "KEY",
                "Activity code=${event.keyCode}(${KeyEvent.keyCodeToString(event.keyCode)}) act=${event.action} dev=${event.device?.name}",
            )
        }
        val learningShortcut = state.learningShortcutAction
        if (learningShortcut != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            event.keyCode !in setOf(
                KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_POWER,
            )
        ) {
            val label = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")
            viewModel.captureShortcutTrigger(
                learningShortcut,
                com.nrlptt.pttapp.model.ShortcutTrigger.forKeyCode(event.keyCode, label),
            )
            return true
        }
        if (state.isLearningPttKey && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            event.keyCode !in setOf(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_APP_SWITCH)
        ) {
            if (BluetoothPttController.isMediaKeyCode(event.keyCode)) {
                BluetoothPttController.getInstance(this).handleMediaKeyEvent(event)
            } else if (!state.isLearningBluetoothDirect) {
                viewModel.dispatch(AppAction.CapturePttKey(com.nrlptt.pttapp.model.PttKeyBinding(event.keyCode)))
            }
            return true
        }
        if (state.pttKeyBinding.matchesKey(event.keyCode)) {
            if (BluetoothPttController.isMediaKeyCode(event.keyCode)) {
                return BluetoothPttController.getInstance(this).handleMediaKeyEvent(event)
            }
            val binding = state.pttKeyBinding
            val splitRelease = binding.releaseKeyCode
            if (splitRelease != null && splitRelease != binding.keyCode) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    viewModel.handleSystemPttRequest(event.keyCode == binding.keyCode)
                }
                return true
            }
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) viewModel.handleSystemPttRequest(true)
                KeyEvent.ACTION_UP -> viewModel.handleSystemPttRequest(false)
                else -> return super.dispatchKeyEvent(event)
            }
            return true
        }
        val matchedShortcut = state.shortcutKeyMap.actionForKeyCode(event.keyCode)
        if (matchedShortcut != null) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    viewModel.triggerShortcutAction(matchedShortcut, source = "KEY:${event.keyCode}")
                }
                KeyEvent.ACTION_UP -> Unit
                else -> return super.dispatchKeyEvent(event)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val companionAction = when (intent?.action) {
            CompanionActionReceiver.ACTION_TALK -> CompanionAction.Talk
            CompanionActionReceiver.ACTION_STOP -> CompanionAction.Stop
            else -> null
        }
        if (companionAction != null && intent != null) {
            val snapshot = SnapshotStore(this).load()
            val valid = WidgetActionValidator.validate(snapshot, companionAction,
                intent.getStringExtra(CompanionActionReceiver.EXTRA_TOKEN).orEmpty(),
                intent.getLongExtra(CompanionActionReceiver.EXTRA_GENERATION, -1), System.currentTimeMillis())
            if (valid) viewModel.dispatch(if (companionAction == CompanionAction.Talk) AppAction.PttDown else AppAction.PttUp)
            return
        }
        if (intent?.data?.scheme == "pttapp" && intent.data?.host == "ptt") {
            val data = intent.data!!
            val action = if (viewModel.state.value.isTransmitting) CompanionAction.Stop else CompanionAction.Talk
            val valid = WidgetActionValidator.validate(SnapshotStore(this).load(), action,
                data.getQueryParameter("token").orEmpty(), data.getQueryParameter("generation")?.toLongOrNull() ?: -1, System.currentTimeMillis())
            if (valid) viewModel.dispatch(if (action == CompanionAction.Stop) AppAction.PttUp else AppAction.PttDown)
        } else if (intent?.data?.scheme == "pttapp" && intent.data?.host == "oidc") {
            viewModel.completeOidcCallback(intent.data!!)
        }
    }

    private fun locateOnce() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = runCatching { getSystemService(LocationManager::class.java) }.getOrNull() ?: return
        val providers = runCatching { manager.allProviders.orEmpty() }.getOrDefault(emptyList())
        val location = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { providers.isEmpty() || it in providers }
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }
            .maxByOrNull { it.time }
        location?.let { viewModel.updateLocation(it.latitude, it.longitude) }
    }

    // Explicitly implement all LocationListener callbacks instead of SAM lambda:
    // on Android 7-9 (API 24-28), onProviderDisabled/onProviderEnabled/onStatusChanged are abstract
    // in the framework bootclasspath, so registering a SAM listener when GPS is off throws AbstractMethodError.
    private val locationListener: LocationListener = object : LocationListener {
        override fun onLocationChanged(location: android.location.Location) {
            if (location.latitude.isFinite() && location.longitude.isFinite() &&
                location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0
            ) {
                viewModel.updateLocation(location.latitude, location.longitude)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = runCatching { getSystemService(LocationManager::class.java) }.getOrNull() ?: return
        val availableProviders = runCatching { manager.allProviders.orEmpty() }.getOrDefault(emptyList())
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
            if (provider in availableProviders && runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)) {
                runCatching { manager.requestLocationUpdates(provider, 30_000, 10f, locationListener) }
            }
        }
        locateOnce()
    }

    private fun stopLocationUpdates() {
        runCatching { getSystemService(LocationManager::class.java)?.removeUpdates(locationListener) }
    }

    private fun exitApp() {
        stopLocationUpdates()
        (application as NrlApplication).shutdownMainViewModel()
        val store = SnapshotStore(this)
        val offlineSnapshot = store.load().copy(
            speaker = "",
            connection = com.nrlptt.pttapp.model.CompanionConnection.DISCONNECTED,
            isTransmitting = false,
            isReceiving = false,
            updatedAt = System.currentTimeMillis(),
        )
        runCatching { store.save(offlineSnapshot) }
        runCatching { com.nrlptt.pttapp.widget.NrlWidgetReceiver.refresh(this) }
        runCatching { stopService(Intent(this, PttSessionService::class.java)) }
        BluetoothPttController.getInstance(this).stop()
        HyteraPdcController.getInstance(this).stopAndAwait()
        finishAndRemoveTask()
    }

    companion object {
        fun context(context: Context) = context
    }
}
