package com.nrlptt.pttapp.database

import org.json.JSONArray
import org.json.JSONObject

object LegacyJsonMigration {
    fun callRecords(json: String): List<CallRecordEntity> {
        val source = JSONArray(json)
        return buildList {
            for (index in 0 until source.length()) {
                val item = source.getJSONObject(index)
                val network = item.optString("network", "NRL").uppercase().takeIf { it in setOf("NRL", "DMR", "FMO") } ?: "NRL"
                add(
                    CallRecordEntity(
                        id = item.getString("id"), callsign = item.optString("callsign"), ssid = item.optInt("ssid", 1),
                        startedAt = item.getLong("startedAt"), durationSeconds = item.optDouble("duration"),
                        codec = item.optString("codec", "Opus"), network = network,
                        serverId = item.optString("server"), groupId = item.optInt("groupId"), qth = item.optString("qth"),
                        deviceName = item.optString("deviceName"), audioFile = item.optString("audioFile").ifBlank { null },
                        transcript = item.optString("transcript").ifBlank { null }, self = item.optBoolean("isSelf"),
                    ),
                )
            }
        }
    }

    fun preferences(values: Map<String, Any?>): Map<String, SettingMetadataEntity> = values.mapValues { (key, value) ->
        val encoded = when (value) {
            null -> ""
            is String, is Number, is Boolean -> value.toString()
            is Collection<*> -> JSONArray(value).toString()
            is Map<*, *> -> JSONObject(value).toString()
            else -> value.toString()
        }
        SettingMetadataEntity(key, encoded)
    }
}
