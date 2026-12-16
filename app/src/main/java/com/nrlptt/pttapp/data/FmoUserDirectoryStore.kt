package com.nrlptt.pttapp.data

import android.content.Context
import com.nrlptt.pttapp.network.fmo.FmoDiscoveredUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class FmoUserDirectoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val throttleMs: Long = 3_000L,
) {
    private val preferences = context.getSharedPreferences("nrl_fmo_users", Context.MODE_PRIVATE)
    private var saveJob: Job? = null
    @Volatile private var pending: List<FmoDiscoveredUser>? = null

    fun load(): List<FmoDiscoveredUser> {
        val raw = preferences.getString(KEY_USERS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val callsign = item.optString("callsign").trim().uppercase()
                if (callsign.isEmpty()) continue
                val uid = item.optLong("uid", -1L).takeIf { it > 0L }?.toULong()
                val freq = if (item.has("freq") && !item.isNull("freq")) item.optDouble("freq", Double.NaN).takeIf { it.isFinite() && it > 0.0 } else null
                val height = if (item.has("height") && !item.isNull("height")) item.optInt("height") else null
                val lat = if (item.has("lat") && !item.isNull("lat")) item.optDouble("lat", Double.NaN).takeIf { it.isFinite() && it in -90.0..90.0 } else null
                val lon = if (item.has("lon") && !item.isNull("lon")) item.optDouble("lon", Double.NaN).takeIf { it.isFinite() && it in -180.0..180.0 } else null
                add(
                    FmoDiscoveredUser(
                        callsign = callsign,
                        uid = uid,
                        name = item.optString("name"),
                        country = item.optString("country"),
                        subtype = item.optString("subtype"),
                        rig = item.optString("rig"),
                        antenna = item.optString("antenna"),
                        frequencyMHz = freq,
                        height = height,
                        latitude = lat,
                        longitude = lon,
                        statusText = item.optString("status"),
                        comment = item.optString("comment"),
                        lastSeen = item.optLong("lastSeen", 0L),
                    ),
                )
            }
        }
    }

    fun scheduleSave(users: List<FmoDiscoveredUser>) {
        pending = users
        if (saveJob?.isActive == true) return
        saveJob = scope.launch(Dispatchers.IO) {
            delay(throttleMs)
            pending?.let(::saveNow)
        }
    }

    fun saveNow(users: List<FmoDiscoveredUser>) {
        saveJob?.cancel()
        pending = null
        val array = JSONArray()
        users.forEach { user ->
            val obj = JSONObject()
                .put("callsign", user.callsign)
                .put("lastSeen", user.lastSeen)
            user.uid?.let { obj.put("uid", it.toLong()) }
            if (user.name.isNotBlank()) obj.put("name", user.name)
            if (user.country.isNotBlank()) obj.put("country", user.country)
            if (user.subtype.isNotBlank()) obj.put("subtype", user.subtype)
            if (user.rig.isNotBlank()) obj.put("rig", user.rig)
            if (user.antenna.isNotBlank()) obj.put("antenna", user.antenna)
            user.frequencyMHz?.let { obj.put("freq", it) }
            user.height?.let { obj.put("height", it) }
            user.latitude?.let { obj.put("lat", it) }
            user.longitude?.let { obj.put("lon", it) }
            if (user.statusText.isNotBlank()) obj.put("status", user.statusText)
            if (user.comment.isNotBlank()) obj.put("comment", user.comment)
            array.put(obj)
        }
        preferences.edit().putString(KEY_USERS, array.toString()).apply()
    }

    companion object {
        private const val KEY_USERS = "users_v1"
    }
}
