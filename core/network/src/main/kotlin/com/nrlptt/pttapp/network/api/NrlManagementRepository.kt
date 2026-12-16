package com.nrlptt.pttapp.network.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class NrlManagementRepository(
    private val request: suspend (NrlOperation, JSONObject) -> ApiResponse,
    private val now: () -> Long = System::currentTimeMillis,
    private val cacheTtlMs: Long = 60_000,
) : AutoCloseable {
    constructor(client: NrlApiClient) : this({ operation, body -> client.call(operation, body) })

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val typeCache = mutableMapOf<Int, Pair<Int, Long>>()
    private val typeRequests = mutableMapOf<Int, Deferred<ApiResponse>>()

    suspend fun execute(operation: NrlOperation, body: JSONObject = JSONObject()) = request(operation, body)
    suspend fun platformServers() = ApiModels.items(request(NrlOperation.PLATFORM_LIST, JSONObject()).json).map(ApiModels::platform)
    suspend fun login(username: String, password: String) = request(NrlOperation.USER_LOGIN, JSONObject().put("username", username).put("password", password))
    suspend fun oidcConfig() = request(NrlOperation.OIDC_CONFIG, JSONObject())
    suspend fun userInfo() = request(NrlOperation.USER_INFO, JSONObject()).json.optJSONObject("data")
    suspend fun changePassword(body: JSONObject) = request(NrlOperation.USER_PASSWORD, body)

    suspend fun groups() = ApiModels.items(request(NrlOperation.GROUP_LIST, JSONObject()).json).map(ApiModels::group)
    suspend fun createGroup(body: JSONObject) = request(NrlOperation.GROUP_CREATE, body)
    suspend fun updateGroup(body: JSONObject) = request(NrlOperation.GROUP_UPDATE, body)
    suspend fun deleteGroup(body: JSONObject) = request(NrlOperation.GROUP_DELETE, body)
    suspend fun group(body: JSONObject) = request(NrlOperation.GROUP_GET, body)

    suspend fun devices(operation: NrlOperation = NrlOperation.DEVICE_QUERY, body: JSONObject = JSONObject()): List<PttDevice> {
        require(operation in setOf(NrlOperation.DEVICE_GET, NrlOperation.MY_DEVICES, NrlOperation.DEVICE_DB_LIST, NrlOperation.DEVICE_QUERY, NrlOperation.GROUP_GET))
        return ApiModels.devices(request(operation, body).json)
    }
    suspend fun sendAt(body: JSONObject) = request(NrlOperation.DEVICE_AT, body)
    suspend fun deleteDevice(body: JSONObject) = request(NrlOperation.DEVICE_DELETE, body)
    suspend fun updateDevice(raw: JSONObject) = request(NrlOperation.DEVICE_UPDATE, raw)

    suspend fun mutateDevice(query: JSONObject, mutation: (JSONObject) -> Unit): JSONObject {
        val targetCallsign = query.optString("callsign").trim()
        val targetSsid = if (query.has("ssid")) query.optInt("ssid", -1) else -1
        fun List<PttDevice>.pick(allowFallbackFirst: Boolean): PttDevice? = firstOrNull { dev ->
            (targetCallsign.isBlank() || dev.callsign.equals(targetCallsign, ignoreCase = true)) &&
                (targetSsid < 0 || dev.ssid == targetSsid)
        } ?: if (allowFallbackFirst && targetCallsign.isBlank() && targetSsid < 0) firstOrNull() else null

        val device = runCatching { devices(NrlOperation.DEVICE_QUERY, query).pick(allowFallbackFirst = true) }.getOrNull()
            ?: runCatching { devices(NrlOperation.MY_DEVICES).pick(allowFallbackFirst = false) }.getOrNull()
            ?: runCatching { devices(NrlOperation.DEVICE_GET, query).pick(allowFallbackFirst = false) }.getOrNull()
            ?: throw ApiError("未找到当前设备信息，请确认设备已在线")
        val updated = device.updateJson().also(mutation)
        request(NrlOperation.DEVICE_UPDATE, updated)
        return updated
    }

    suspend fun users() = ApiModels.items(request(NrlOperation.USER_LIST, JSONObject()).json).map(ApiModels::user)
    suspend fun createUser(body: JSONObject) = request(NrlOperation.USER_CREATE, body)
    suspend fun updateUser(body: JSONObject) = request(NrlOperation.USER_UPDATE, body)
    suspend fun deleteUser(body: JSONObject) = request(NrlOperation.USER_DELETE, body)

    suspend fun registrations() = ApiModels.items(request(NrlOperation.REG_LIST, JSONObject()).json).map(ApiModels::registration)
    suspend fun addRegistration(body: JSONObject) = request(NrlOperation.REG_ADD, body)
    suspend fun deleteRegistration(body: JSONObject) = request(NrlOperation.REG_DELETE, body)

    suspend fun nodes() = ApiModels.items(request(NrlOperation.SERVER_LIST, JSONObject()).json).map(ApiModels::node)
    suspend fun createNode(body: JSONObject) = request(NrlOperation.SERVER_CREATE, body)
    suspend fun updateNode(body: JSONObject) = request(NrlOperation.SERVER_UPDATE, body)
    suspend fun deleteNode(body: JSONObject) = request(NrlOperation.SERVER_DELETE, body)

    suspend fun groupType(groupId: Int): Int {
        mutex.withLock {
            typeCache[groupId]?.let { (type, timestamp) -> if (now() - timestamp < cacheTtlMs) return type }
        }
        val deferred = mutex.withLock {
            typeRequests[groupId] ?: scope.async {
                request(NrlOperation.GROUP_GET, JSONObject().put("group_id", groupId.toString()))
            }.also { typeRequests[groupId] = it }
        }
        try {
            val response = deferred.await()
            val data = response.json.optJSONObject("data")
            val type = data?.optInt("type") ?: ApiModels.items(response.json).firstOrNull()?.optInt("type") ?: 0
            mutex.withLock { typeCache[groupId] = type to now() }
            return type
        } finally {
            mutex.withLock { if (typeRequests[groupId] === deferred) typeRequests.remove(groupId) }
        }
    }

    override fun close() { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
}
