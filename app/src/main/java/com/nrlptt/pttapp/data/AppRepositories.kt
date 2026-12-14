package com.nrlptt.pttapp.data

import android.content.Context

class AppRepositories(context: Context) {
    val settings = SettingsStore(context)
    val history = HistoryStore(context, (context.applicationContext as com.nrlptt.pttapp.NrlApplication).database)
    val tones = TailToneStore(context)
    val customServers = CustomServerStore((context.applicationContext as com.nrlptt.pttapp.NrlApplication).database)
    val authStorage = com.nrlptt.pttapp.auth.SharedPreferencesAuthStorage(context)
    val legacySnapshots = LegacySnapshotRepository(context)
    val location = com.nrlptt.pttapp.location.LocationRepository((context.applicationContext as com.nrlptt.pttapp.NrlApplication).database)
    val locationSettings = com.nrlptt.pttapp.location.LocationSettingsStore(context)
}
