package com.nrlptt.pttapp.model

import org.json.JSONArray
import org.json.JSONObject

object DmrConfigurationJson {
    fun decode(text: String): DmrConfiguration {
        val json = JSONObject(text)
        val defaults = DmrConfiguration()
        val type = DmrNetworkType.fromRaw(json.string("networkType", defaults.networkType.rawValue))
        val slot = if (json.int("slot", 2) == 1) 1 else 2
        val decodedTalkgroup = if (json.has("talkgroup")) json.optInt("talkgroup") else null
        val slot1 = json.int("slot1Talkgroup", if (slot == 1) decodedTalkgroup ?: defaults.slot1Talkgroup else defaults.slot1Talkgroup)
        val slot2 = json.int("slot2Talkgroup", if (slot == 2) decodedTalkgroup ?: defaults.slot2Talkgroup else defaults.slot2Talkgroup)
        val favorites = if (json.has("favoriteTalkgroups")) decodeTalkgroups(json.getJSONArray("favoriteTalkgroups")) else defaults.favoriteTalkgroups
        return defaults.copy(
            callsign = json.string("callsign", defaults.callsign),
            dmrId = json.int("dmrID", defaults.dmrId),
            password = json.string("password", defaults.password),
            server = json.string("dmrServer", defaults.server),
            port = json.int("dmrPort", defaults.port),
            networkType = type,
            networkName = type.displayName,
            colorCode = json.int("colorCode", defaults.colorCode),
            slot = slot,
            slot1Talkgroup = slot1,
            slot2Talkgroup = slot2,
            slot1Name = json.string("slot1Name", defaults.slot1Name),
            slot2Name = json.string("slot2Name", defaults.slot2Name),
            dualSlotMonitor = if (json.has("dualSlotMonitor")) json.optBoolean("dualSlotMonitor") else defaults.dualSlotMonitor,
            essid = json.int("essid", defaults.essid),
            module = json.string("module", defaults.module),
            bmOptions = json.string("bmOptions", defaults.bmOptions),
            favoriteTalkgroups = favorites,
        ).let { config -> decodedTalkgroup?.let { config.withTalkgroup(slot, it) } ?: config }
    }

    fun encode(config: DmrConfiguration): String = JSONObject()
        .put("callsign", config.callsign)
        .put("dmrID", config.dmrId)
        .put("password", config.password)
        .put("talkgroup", config.currentTalkgroup)
        .put("networkType", config.networkType.rawValue)
        .put("dmrServer", config.server)
        .put("dmrPort", config.port)
        .put("colorCode", config.colorCode)
        .put("slot", config.slot)
        .put("slot1Talkgroup", config.slot1Talkgroup)
        .put("slot2Talkgroup", config.slot2Talkgroup)
        .put("slot1Name", config.slot1Name)
        .put("slot2Name", config.slot2Name)
        .put("dualSlotMonitor", config.dualSlotMonitor)
        .put("essid", config.essid)
        .put("module", config.module)
        .put("bmOptions", config.bmOptions)
        .put("favoriteTalkgroups", JSONArray().apply {
            config.favoriteTalkgroups.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
        }).toString()

    private fun decodeTalkgroups(array: JSONArray): List<DmrTalkgroup> = buildList {
        for (index in 0 until array.length()) {
            when (val item = array.get(index)) {
                is Number -> add(DmrTalkgroup(item.toInt()))
                is JSONObject -> add(DmrTalkgroup(item.getInt("id"), item.optString("name")))
            }
        }
    }

    private fun JSONObject.string(key: String, default: String): String =
        if (has(key) && !isNull(key)) getString(key) else default
    private fun JSONObject.int(key: String, default: Int): Int = if (has(key)) optInt(key, default) else default
}
