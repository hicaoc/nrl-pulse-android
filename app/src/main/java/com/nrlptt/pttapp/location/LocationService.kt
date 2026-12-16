package com.nrlptt.pttapp.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class LocationService(context: Context) {
    private val appContext = context.applicationContext
    private val manager: LocationManager? = runCatching { appContext.getSystemService(LocationManager::class.java) }.getOrNull()

    fun updates(): Flow<Location> = callbackFlow {
        // Implement all LocationListener methods explicitly to avoid AbstractMethodError on API 24-28 when GPS is off.
        val listener: LocationListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (location.latitude.isFinite() && location.longitude.isFinite()) {
                    trySend(location)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

            override fun onProviderEnabled(provider: String) = Unit

            override fun onProviderDisabled(provider: String) = Unit
        }
        val permitted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val locationManager = manager
        if (!permitted) {
            close(IllegalStateException("需要位置权限"))
        } else if (locationManager == null) {
            close(IllegalStateException("定位服务不可用"))
        } else {
            val allProviders = runCatching { locationManager.allProviders.orEmpty() }.getOrDefault(emptyList())
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { it in allProviders && runCatching { locationManager.isProviderEnabled(it) }.getOrDefault(false) }
            if (providers.isEmpty()) {
                close(IllegalStateException("定位服务未开启"))
            } else {
                var registered = false
                providers.forEach { provider ->
                    if (runCatching { locationManager.requestLocationUpdates(provider, 5000, 5f, listener) }.isSuccess) {
                        registered = true
                    }
                }
                if (!registered) close(IllegalStateException("定位服务不可用"))
            }
        }
        awaitClose { runCatching { manager?.removeUpdates(listener) } }
    }
}
