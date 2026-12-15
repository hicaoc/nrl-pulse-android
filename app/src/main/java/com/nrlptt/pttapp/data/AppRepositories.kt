package com.nrlptt.pttapp.data

import android.content.Context

class AppRepositories(context: Context) {
    private val appContext = context.applicationContext
    val settings by lazy { SettingsStore(appContext) }
    val history by lazy { HistoryStore(appContext, (appContext as com.nrlptt.pttapp.NrlApplication).database) }
    val tones by lazy { TailToneStore(appContext) }
    val customServers by lazy { CustomServerStore((appContext as com.nrlptt.pttapp.NrlApplication).database) }
    val authStorage by lazy { com.nrlptt.pttapp.auth.SharedPreferencesAuthStorage(appContext) }
    val legacySnapshots by lazy { LegacySnapshotRepository(appContext) }
    val location by lazy { com.nrlptt.pttapp.location.LocationRepository((appContext as com.nrlptt.pttapp.NrlApplication).database) }
    val locationSettings by lazy { com.nrlptt.pttapp.location.LocationSettingsStore(appContext) }
}
