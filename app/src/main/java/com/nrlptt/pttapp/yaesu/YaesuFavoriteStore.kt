package com.nrlptt.pttapp.yaesu

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class YaesuFavorite(val id: String = UUID.randomUUID().toString(), val label: String = "", val frequencyHz: Long, val mode: String)
class YaesuFavoriteStore(context: Context) {
    private val preferences = context.getSharedPreferences("yaesu", Context.MODE_PRIVATE)
    fun load(): List<YaesuFavorite> {
        val text = preferences.getString("favorites", null) ?: return defaults().also(::save)
        return runCatching {
            val array = JSONArray(text)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                YaesuFavorite(item.optString("id", UUID.randomUUID().toString()), item.optString("label"), item.getLong("frequencyHz"), item.getString("mode"))
            }
        }.getOrElse { defaults() }
    }
    fun save(favorites: List<YaesuFavorite>) {
        val array = JSONArray()
        favorites.forEach { array.put(JSONObject().put("id", it.id).put("label", it.label).put("frequencyHz", it.frequencyHz).put("mode", it.mode)) }
        preferences.edit().putString("favorites", array.toString()).apply()
    }
    fun add(favorites: List<YaesuFavorite>, frequencyHz: Long, mode: String, label: String = ""): List<YaesuFavorite> {
        if (favorites.any { it.frequencyHz == frequencyHz && it.mode == mode }) return favorites
        return (favorites + YaesuFavorite(label = label.ifBlank { "${frequencyHz / 1000000.0} MHz" }, frequencyHz = frequencyHz, mode = mode)).also(::save)
    }
    fun delete(favorites: List<YaesuFavorite>, id: String) = favorites.filterNot { it.id == id }.also(::save)
    private fun defaults() = listOf(
        YaesuFavorite(label = "中文 SSB", frequencyHz = 7080000, mode = "LSB"),
        YaesuFavorite(label = "20m DX", frequencyHz = 14270000, mode = "USB"),
        YaesuFavorite(label = "FT8", frequencyHz = 14074000, mode = "USB"),
    )
}
