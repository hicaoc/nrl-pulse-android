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
    fun updateJson(): JSONObject = JSONObject(raw.toString())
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
                ?: data.optJSONObject("items")?.objects()
                ?: data.optJSONArray("devices")?.objects()
                ?: data.optJSONObject("devices")?.objects()
                ?: data.optJSONArray("devmap")?.objects()
                ?: data.optJSONObject("devmap")?.objects()
                ?: if (data.has("callsign") || data.has("id") || data.has("ssid")) listOf(data) else emptyList()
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

    private fun JSONArray.objects() = buildList { for (index in 0 until length()) optJSONObject(index)?.let(::add) }
    private fun JSONObject.objects() = buildList { for (key in keys()) optJSONObject(key)?.let(::add) }
}
