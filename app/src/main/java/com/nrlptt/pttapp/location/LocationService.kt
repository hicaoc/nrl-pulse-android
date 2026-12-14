package com.nrlptt.pttapp.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class LocationService(context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val appContext = context.applicationContext
    fun updates(): Flow<Location> = callbackFlow {
        val listener = LocationListener { location -> trySend(location) }
        val permitted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!permitted) close(IllegalStateException("需要位置权限"))
        else {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter(manager::isProviderEnabled)
            if (providers.isEmpty()) close(IllegalStateException("定位服务未开启"))
            else providers.forEach { provider -> manager.requestLocationUpdates(provider, 5000, 5f, listener) }
        }
        awaitClose { runCatching { manager.removeUpdates(listener) } }
    }
}
