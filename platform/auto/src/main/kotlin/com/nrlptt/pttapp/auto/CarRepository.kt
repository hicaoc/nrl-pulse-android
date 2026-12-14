package com.nrlptt.pttapp.auto

import android.content.Context
import com.nrlptt.pttapp.widget.SnapshotStore
import org.json.JSONArray
import org.json.JSONObject

data class CarRoom(val id: Int, val name: String, val online: Int, val recent: Boolean, val speaker: String = "")
class CarRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("auto", Context.MODE_PRIVATE)
    fun snapshot() = SnapshotStore(appContext).load()
    fun saveRooms(rooms: List<CarRoom>) {
        val array = JSONArray()
        rooms.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("online", it.online).put("recent", it.recent).put("speaker", it.speaker)) }
        preferences.edit().putString("rooms", array.toString()).apply()
    }
    fun rooms(recentOnly: Boolean = false): List<CarRoom> = runCatching {
        val array = JSONArray(preferences.getString("rooms", "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            CarRoom(item.getInt("id"), item.getString("name"), item.optInt("online"), item.optBoolean("recent"), item.optString("speaker"))
        }.filter { !recentOnly || it.recent }.sortedWith(compareByDescending<CarRoom> { it.recent }.thenByDescending { it.online }.thenBy { it.name })
    }.getOrDefault(emptyList())
    fun page(rooms: List<CarRoom>, page: Int, size: Int = 6) = rooms.drop(page.coerceAtLeast(0) * size).take(size)
}
