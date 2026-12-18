package com.nrlptt.pttapp.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nrlptt.pttapp.R

private data class PermissionEntry(val label: Int, val rationale: Int, val permissions: List<String>, val minSdk: Int = 23)

@Composable
fun PermissionSettingsScreen() {
    val context = LocalContext.current
    val activity = context as? Activity
    val preferences = remember { context.getSharedPreferences("permission_requests", android.content.Context.MODE_PRIVATE) }
    var revision by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revision++
    }
    val entries = listOf(
        PermissionEntry(R.string.permission_microphone, R.string.permission_microphone_rationale, listOf(Manifest.permission.RECORD_AUDIO)),
        PermissionEntry(R.string.permission_location, R.string.permission_location_rationale, listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
        PermissionEntry(R.string.permission_notifications, R.string.permission_notifications_rationale, listOf(Manifest.permission.POST_NOTIFICATIONS), 33),
        PermissionEntry(R.string.permission_bluetooth, R.string.permission_bluetooth_rationale, listOf(Manifest.permission.BLUETOOTH_CONNECT), 31),
        PermissionEntry(R.string.permission_local_network, R.string.permission_local_network_rationale, listOf(Manifest.permission.NEARBY_WIFI_DEVICES), 33),
        PermissionEntry(R.string.permission_phone, R.string.permission_phone_rationale, listOf(Manifest.permission.READ_PHONE_STATE)),
    )
    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        Text(stringResource(R.string.s_9d2ba0e5ff3e3d5b), Modifier.padding(bottom = 12.dp))
        entries.forEach { entry ->
            val supported = Build.VERSION.SDK_INT >= entry.minSdk
            val granted = revision >= 0 && (!supported || entry.permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
            val requested = entry.permissions.any { preferences.getBoolean(it, false) }
            val permanentlyDenied = !granted && requested && activity != null && entry.permissions.none {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
            val isMicrophone = Manifest.permission.RECORD_AUDIO in entry.permissions
            val action = when {
                granted && isMicrophone -> "${stringResource(R.string.permission_granted)} · ${stringResource(R.string.permission_open_settings)}"
                granted -> stringResource(R.string.permission_granted)
                permanentlyDenied -> stringResource(R.string.permission_open_settings)
                else -> stringResource(R.string.permission_allow)
            }
            SettingsRow(Icons.Rounded.Security, com.nrlptt.pttapp.ui.theme.NrlPurple,
                stringResource(entry.label), stringResource(entry.rationale), trailing = { Text(action) }, onClick = if (granted && !isMicrophone) null else {
                    {
                        if (granted || permanentlyDenied || !supported) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                            }
                        } else {
                            entry.permissions.forEach { preferences.edit().putBoolean(it, true).apply() }
                            runCatching { launcher.launch(entry.permissions.toTypedArray()) }
                        }
                    }
                })
        }
        val ignoringBatteryOptimizations = remember(revision) {
            runCatching {
                context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
            }.getOrDefault(false)
        }
        SettingsRow(
            icon = Icons.Rounded.Security,
            color = com.nrlptt.pttapp.ui.theme.NrlGreen,
            title = stringResource(R.string.permission_battery),
            subtitle = stringResource(R.string.permission_battery_rationale),
            trailing = {
                Text(
                    stringResource(
                        if (ignoringBatteryOptimizations) R.string.permission_granted else R.string.permission_allow,
                    ),
                )
            },
            onClick = if (ignoringBatteryOptimizations) null else {
                { requestIgnoreBatteryOptimizations(context) }
            },
        )
    }
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: android.content.Context) {
    val openedDirect = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        true
    }.getOrDefault(false)
    if (openedDirect) return
    val openedList = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        true
    }.getOrDefault(false)
    if (openedList) return
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }
}
