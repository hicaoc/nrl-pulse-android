package com.nrlptt.pttapp.data

import android.content.Context
import com.nrlptt.pttapp.network.fmo.FmoDiscoveredServer
import com.nrlptt.pttapp.protocol.FmoBase64Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class FmoServerDirectoryStore(
    context: Context,
    private val scope: CoroutineScope,
    private val throttleMs: Long = 2_000L,
) {
    private val preferences = context.getSharedPreferences("nrl_fmo_directory", Context.MODE_PRIVATE)
    private var saveJob: Job? = null
    @Volatile private var pending: List<FmoDiscoveredServer>? = null

    fun load(): List<FmoDiscoveredServer> {
        val raw = preferences.getString(KEY_SERVERS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val host = item.optString("host").trim()
                if (host.isEmpty()) continue
                val fpText = item.optString("fingerprint")
                val fingerprint = if (fpText.isNotBlank()) runCatching { FmoBase64Url.decode(fpText) }.getOrNull() else null
                val uidVal = item.optLong("uid", -1L).takeIf { it > 0L }?.toULong()
                add(
                    FmoDiscoveredServer(
                        host = host,
                        port = item.optInt("port", 1883),
                        callsign = item.optString("callsign"),
                        name = item.optString("name"),
                        uid = uidVal,
                        fingerprint = fingerprint,
                        online = item.optInt("online", 0),
                        total = item.optInt("total", 0),
                        lastSeen = item.optLong("lastSeen", 0L),
                        favorite = item.optBoolean("favorite", false),
                    ),
                )
            }
        }
    }

    fun scheduleSave(servers: List<FmoDiscoveredServer>) {
        pending = servers
        if (saveJob?.isActive == true) return
        saveJob = scope.launch(Dispatchers.IO) {
            delay(throttleMs)
            pending?.let(::saveNow)
        }
    }

    fun saveNow(servers: List<FmoDiscoveredServer>) {
        saveJob?.cancel()
        pending = null
        val array = JSONArray()
        servers.forEach { server ->
            val obj = JSONObject()
                .put("host", server.host)
                .put("port", server.port)
                .put("callsign", server.callsign)
                .put("name", server.name)
                .put("online", server.online)
                .put("total", server.total)
                .put("lastSeen", server.lastSeen)
                .put("favorite", server.favorite)
            server.uid?.let { obj.put("uid", it.toLong()) }
            server.fingerprint?.takeIf { it.isNotEmpty() }?.let { obj.put("fingerprint", FmoBase64Url.encode(it)) }
            array.put(obj)
        }
        preferences.edit().putString(KEY_SERVERS, array.toString()).apply()
    }

    companion object {
        private const val KEY_SERVERS = "servers_v1"
    }
}
