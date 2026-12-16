package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import com.nrlptt.pttapp.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class NrlApiException(message: String, val authenticationFailed: Boolean = false) : IOException(message)

object NrlApiParser {
    fun check(json: JSONObject) {
        val code = json.optInt("code")
        if (code != 20000 && code != 60204) {
            val authFailed = code == 401 || code == 403 || code == 50008 || code == 50012 || code == 50014
            throw NrlApiException(extractErrorMessage(json, code), authenticationFailed = authFailed)
        }
    }

    private fun JSONObject.nonBlankString(key: String): String? {
        if (isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun extractErrorMessage(json: JSONObject, code: Int): String {
        json.nonBlankString("message")?.let { return it }
        json.nonBlankString("msg")?.let { return it }
        when (val data = json.opt("data")) {
            is JSONObject -> {
                data.nonBlankString("message")?.let { return it }
                data.nonBlankString("msg")?.let { return it }
                data.nonBlankString("error")?.let { return it }
            }
            is String -> data.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }?.let { return it }
        }
        return if (code != 0) "服务器请求失败 ($code)" else "服务器请求失败"
    }

    fun token(json: JSONObject): String {
        check(json)
        val data = json.optJSONObject("data")
        val value = data?.optString("token")?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        if (value != null) return value
        val msg = json.optString("message").ifBlank { json.optString("msg") }
        throw NrlApiException(msg.ifBlank { "用户名或密码错误" }, authenticationFailed = true)
    }

    fun platformServers(json: JSONObject): List<ServerProfile> {
        check(json)
        val items = json.getJSONObject("data").optJSONArray("items") ?: JSONArray()
        return buildList {
            for (index in 0 until items.length()) {
                val item = items.getJSONObject(index)
                val rawHost = item.optString("host")
                val port = item.optString("port", "60050").toIntOrNull() ?: 60050
                add(ServerProfile(
                    id = "$rawHost:$port",
                    name = item.optString("name", rawHost),
                    apiUrl = "https://$rawHost",
                    udpHost = rawHost.substringBefore(":"),
                    udpPort = port,
                    online = item.optInt("online"),
                    total = item.optInt("total"),
                ))
            }
        }.distinctBy { it.id }
    }

    fun groups(json: JSONObject): List<PttGroup> {
        check(json)
        val data = json.opt("data")
        val items = mutableListOf<JSONObject>()
        when (data) {
            is JSONArray -> for (index in 0 until data.length()) data.optJSONObject(index)?.let(items::add)
            is JSONObject -> {
                val array = data.optJSONArray("items")
                val map = data.optJSONObject("items")
                if (array != null) for (index in 0 until array.length()) array.optJSONObject(index)?.let(items::add)
                if (map != null) for (key in map.keys()) map.optJSONObject(key)?.let(items::add)
            }
        }
        return items.map(::group).distinctBy { it.id }.sortedBy { it.id }
    }

    fun group(json: JSONObject) = PttGroup(
        id = json.optInt("id"),
        name = json.optString("name", "房间 ${json.optInt("id")}"),
        type = json.optInt("type"),
        onlineCount = json.optInt("online_dev_number", json.optInt("online", json.optInt("online_count", json.optInt("onlineCount")))),
        deviceCount = json.optInt("total_dev_number", json.optInt("dev_count", json.optInt("device_count", json.optInt("total")))),
        note = json.optString("note"),
    )

    fun groupFromDetail(json: JSONObject): PttGroup? {
        check(json)
        val data = json.optJSONObject("data") ?: return null
        if (!data.has("id") && !data.has("name")) return null
        val base = group(data)
        val devList = mutableListOf<JSONObject>()
        when (val devmap = data.opt("devmap")) {
            is JSONArray -> for (index in 0 until devmap.length()) devmap.optJSONObject(index)?.let(devList::add)
            is JSONObject -> for (key in devmap.keys()) devmap.optJSONObject(key)?.let(devList::add)
        }
        if (devList.isEmpty()) return base
        val online = devList.count { item ->
            when {
                item.has("is_online") -> item.optBoolean("is_online", false) || item.optInt("is_online", 0) == 1
                item.has("online") -> item.optBoolean("online", false) || item.optInt("online", 0) == 1
                else -> false
            }
        }
        return base.copy(
            onlineCount = if (base.onlineCount > 0) base.onlineCount else online,
            deviceCount = if (base.deviceCount > 0) base.deviceCount else devList.size,
        )
    }

    fun devices(json: JSONObject): List<PttDevice> {
        check(json)
        val data = json.opt("data")
        val items = mutableListOf<JSONObject>()
        fun addCollection(obj: Any?) {
            when (obj) {
                is JSONArray -> for (index in 0 until obj.length()) obj.optJSONObject(index)?.let(items::add)
                is JSONObject -> {
                    if (obj.has("callsign") || obj.has("id") || obj.has("ssid")) items += obj
                    else for (key in obj.keys()) obj.optJSONObject(key)?.let(items::add)
                }
            }
        }
        when (data) {
            is JSONArray -> addCollection(data)
            is JSONObject -> {
                val container = data.opt("items") ?: data.opt("devices") ?: data.opt("devmap")
                if (container != null) addCollection(container)
                else if (data.has("callsign") || data.has("id") || data.has("ssid")) items += data
            }
        }
        return items.map { item ->
            val online = when {
                item.has("is_online") -> item.optBoolean("is_online", false) || item.optInt("is_online", 0) == 1
                item.has("online") -> item.optBoolean("online", false) || item.optInt("online", 0) == 1
                else -> false
            }
            PttDevice(
                callsign = item.optString("callsign"),
                ssid = item.optInt("ssid", 1),
                name = item.optString("name"),
                dmrId = item.optString("dmrid"),
                qth = item.optString("qth"),
                model = item.optString("dev_model_name", item.optString("model")),
                isOnline = online,
                status = item.optInt("status"),
                groupId = item.optInt("group_id"),
                id = item.optInt("id"),
                priority = item.optInt("priority", 100),
            )
        }
    }
}

class NrlApi {
    var token: String? = null
        private set

    fun restoreToken(value: String?) { token = value?.takeIf { it.isNotBlank() } }
    fun clearToken() { token = null }

    suspend fun platformServers(): List<ServerProfile> = withContext(Dispatchers.IO) {
        NrlApiParser.platformServers(request(URL("https://nrlptt.com/platform/list"), "POST", JSONObject()))
    }

    suspend fun login(server: ServerProfile, username: String, password: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username).put("password", password)
        val result = NrlApiParser.token(request(URL("${server.apiUrl.trimEnd('/')}/user/login"), "POST", body))
        token = result
        result
    }

    suspend fun userInfo(server: ServerProfile): JSONObject = withContext(Dispatchers.IO) {
        val json = authenticated(server, "/user/info", "GET")
        NrlApiParser.check(json)
        json.getJSONObject("data")
    }

    suspend fun groups(server: ServerProfile): List<PttGroup> = withContext(Dispatchers.IO) {
        NrlApiParser.groups(authenticated(server, "/group/list/mini", "POST", JSONObject()))
    }

    suspend fun groupDetail(server: ServerProfile, groupId: Int): List<PttDevice> = withContext(Dispatchers.IO) {
        NrlApiParser.devices(authenticated(server, "/group/get", "POST", JSONObject().put("group_id", groupId.toString())))
    }

    suspend fun device(server: ServerProfile, callsign: String, ssid: Int): PttDevice? = withContext(Dispatchers.IO) {
        val normalizedCallsign = callsign.trim().uppercase()
        if (normalizedCallsign.isBlank()) return@withContext null
        val body = JSONObject().put("callsign", normalizedCallsign).put("ssid", ssid)
        val json = request(URL("${server.apiUrl.trimEnd('/')}/device/get"), "POST", body, token)
        val parsed = NrlApiParser.devices(json)
        parsed.firstOrNull { it.callsign.equals(normalizedCallsign, ignoreCase = true) && it.ssid == ssid }
            ?: parsed.firstOrNull()
    }

    suspend fun groupInfo(server: ServerProfile, groupId: Int): PttGroup? = withContext(Dispatchers.IO) {
        val body = JSONObject().put("group_id", groupId.toString())
        val json = request(URL("${server.apiUrl.trimEnd('/')}/group/get"), "POST", body, token)
        NrlApiParser.groupFromDetail(json)
    }

    suspend fun myDevices(server: ServerProfile): List<PttDevice> = withContext(Dispatchers.IO) {
        NrlApiParser.devices(authenticated(server, "/device/mydevlist", "POST", JSONObject()))
    }

    suspend fun allDevices(server: ServerProfile): List<PttDevice> = withContext(Dispatchers.IO) {
        NrlApiParser.devices(authenticated(server, "/device/db/list", "POST", JSONObject()))
    }

    suspend fun createGroup(server: ServerProfile, name: String, type: Int, note: String): Int = withContext(Dispatchers.IO) {
        val body = JSONObject().put("name", name).put("type", type).put("note", note)
        val json = authenticated(server, "/group/create", "POST", body)
        NrlApiParser.check(json)
        json.optJSONObject("data")?.optInt("id") ?: 0
    }

    suspend fun deleteGroup(server: ServerProfile, groupId: Int) = withContext(Dispatchers.IO) {
        NrlApiParser.check(authenticated(server, "/group/delete", "POST", JSONObject().put("id", groupId)))
    }

    suspend fun changePassword(server: ServerProfile, userId: Int, password: String) = withContext(Dispatchers.IO) {
        NrlApiParser.check(authenticated(server, "/user/password", "POST", JSONObject().put("id", userId).put("password", password)))
    }

    private fun authenticated(server: ServerProfile, path: String, method: String, body: JSONObject? = null): JSONObject {
        val auth = token ?: throw NrlApiException("请先登录", true)
        return request(URL("${server.apiUrl.trimEnd('/')}$path"), method, body, auth)
    }

    private fun request(url: URL, method: String, body: JSONObject?, token: String? = null): JSONObject {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            if (token != null) {
                setRequestProperty("x-token", token)
                if (token.startsWith("hamid_pat_")) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            body?.let { value -> connection.outputStream.bufferedWriter().use { it.write(value.toString()) } }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val serverMessage = runCatching {
                JSONObject(text).let { j -> j.optString("message").ifBlank { j.optString("msg") } }
            }.getOrDefault("")
            if (code == 401 || code == 403) {
                this.token = null
                val fallback = if (token == null) "用户名或密码错误" else "登录已过期，请重新登录"
                throw NrlApiException(serverMessage.ifBlank { fallback }, true)
            }
            if (code !in 200..299) {
                throw NrlApiException(serverMessage.ifBlank { "网络请求失败（$code）" })
            }
            runCatching { JSONObject(text) }.getOrElse {
                throw NrlApiException("服务器返回数据格式错误")
            }
        } finally {
            connection.disconnect()
        }
    }
}
