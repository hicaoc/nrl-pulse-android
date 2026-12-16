package com.nrlptt.pttapp.network.api

import org.json.JSONArray
import org.json.JSONObject

data class PttDevice(
    val callsign: String,
    val ssid: Int,
    val name: String,
    val dmrId: String,
    val qth: String,
    val model: String,
    val online: Boolean,
    val raw: JSONObject,
) {
    fun updateJson(): JSONObject {
        val copy = JSONObject(raw.toString())
        if (copy.has("dmrid")) {
            val dmridValue = copy.opt("dmrid")
            if (dmridValue == null || dmridValue === JSONObject.NULL || dmridValue is String) {
                val parsed = (dmridValue as? String)?.trim()?.toIntOrNull() ?: 0
                copy.put("dmrid", parsed)
            }
        }
        listOf("id", "ssid", "group_id", "status", "dev_model", "dev_type", "rf_type", "priority").forEach { key ->
            val value = copy.opt(key)
            if (value is String) {
                value.trim().toIntOrNull()?.let { copy.put(key, it) }
            }
        }
        val chanName = copy.opt("chan_name")
        if (chanName is JSONObject) {
            val indexed = buildMap {
                for (key in chanName.keys()) {
                    val idx = key.toIntOrNull() ?: continue
                    if (idx >= 0) put(idx, if (chanName.isNull(key)) "" else chanName.optString(key))
                }
            }
            val maxIndex = indexed.keys.maxOrNull() ?: -1
            val array = JSONArray()
            for (index in 0..maxIndex) array.put(indexed[index].orEmpty())
            copy.put("chan_name", array)
        }
        return copy
    }
}

data class PttUser(val id: Int, val username: String, val callsign: String, val raw: JSONObject)
data class PttRegistration(val id: Int, val username: String, val callsign: String, val raw: JSONObject)
data class PttGroup(val id: Int, val name: String, val type: Int, val raw: JSONObject)
data class PttServerNode(val id: Int, val name: String, val host: String, val port: Int, val raw: JSONObject)
data class PlatformServer(val name: String, val host: String, val port: Int, val online: Int, val total: Int, val raw: JSONObject)

object ApiModels {
    fun items(json: JSONObject): List<JSONObject> {
        val data = json.opt("data")
        return when (data) {
            is JSONArray -> data.objects()
            is JSONObject -> data.optJSONArray("items")?.objects()
                ?: data.optJSONObject("items")?.itemObjects()
                ?: data.optJSONArray("devices")?.objects()
                ?: data.optJSONObject("devices")?.itemObjects()
                ?: data.optJSONArray("devmap")?.objects()
                ?: data.optJSONObject("devmap")?.itemObjects()
                ?: if (data.isSingleEntity()) listOf(data) else emptyList()
            else -> emptyList()
        }
    }

    fun device(raw: JSONObject): PttDevice {
        val online = when {
            raw.has("is_online") -> raw.optBoolean("is_online", false) || raw.optInt("is_online", 0) == 1
            raw.has("online") -> raw.optBoolean("online", false) || raw.optInt("online", 0) == 1
            else -> false
        }
        return PttDevice(
            raw.optString("callsign"), raw.optInt("ssid", 1), raw.optString("name"),
            raw.optString("dmrid"), raw.optString("qth"),
            raw.optString("dev_model_name", raw.optString("model")),
            online, JSONObject(raw.toString()),
        )
    }
    fun devices(json: JSONObject): List<PttDevice> = items(json).map(::device)
    fun user(raw: JSONObject) = PttUser(
        raw.optInt("id"),
        raw.optString("phone").ifBlank { raw.optString("username") },
        raw.optString("callsign"),
        raw,
    )
    fun registration(raw: JSONObject) = PttRegistration(
        raw.optInt("id"),
        raw.optString("phone").ifBlank { raw.optString("username") },
        raw.optString("callsign"),
        raw,
    )
    fun group(raw: JSONObject) = PttGroup(raw.optInt("id"), raw.optString("name"), raw.optInt("type"), raw)
    fun node(raw: JSONObject) = PttServerNode(
        raw.optInt("id"),
        raw.optString("name"),
        raw.optString("dns_name").ifBlank { raw.optString("ip_addr").ifBlank { raw.optString("host") } },
        raw.optString("udp_port").toIntOrNull() ?: raw.optInt("port"),
        raw,
    )
    fun platform(raw: JSONObject) = PlatformServer(
        raw.optString("name", raw.optString("host")), raw.optString("host").substringBefore(":"),
        raw.optString("port", "60050").toIntOrNull() ?: 60050, raw.optInt("online"), raw.optInt("total"), raw,
    )

    private fun JSONObject.isSingleEntity(): Boolean = has("callsign") || has("id") || has("ssid")
    private fun JSONObject.itemObjects(): List<JSONObject> = if (isSingleEntity()) listOf(this) else objects()
    private fun JSONArray.objects() = buildList { for (index in 0 until length()) optJSONObject(index)?.let(::add) }
    private fun JSONObject.objects() = buildList { for (key in keys()) optJSONObject(key)?.let(::add) }
}
