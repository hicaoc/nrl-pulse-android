package com.nrlptt.pttapp.platform.push

import android.content.Context
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class PushRegistration(
    val pushToken: String,
    val serverUrl: String,
    val channelUuid: String,
    val groupId: String,
    val generation: Long,
    val ownSpeaker: String,
    val ownDmrId: String,
)

interface PushRemote {
    suspend fun register(registration: PushRegistration, accessToken: String)
    suspend fun unregister(registration: PushRegistration, accessToken: String)
}

interface PushRegistrationStore {
    fun load(): PushRegistration?
    fun save(registration: PushRegistration?)
}

class HttpPushTokenRepository(
    private val serviceUrl: String,
    private val client: OkHttpClient = OkHttpClient(),
) : PushRemote {
    override suspend fun register(registration: PushRegistration, accessToken: String) = request(
        "/push/token/register", registration, accessToken,
        JSONObject().put("push_token", registration.pushToken).put("channel_uuid", registration.channelUuid)
            .put("group_id", registration.groupId).put("platform", "android"),
    )

    override suspend fun unregister(registration: PushRegistration, accessToken: String) = request(
        "/push/token/unregister", registration, accessToken,
        JSONObject().put("channel_uuid", registration.channelUuid),
    )

    private suspend fun request(path: String, registration: PushRegistration, accessToken: String, body: JSONObject) = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) { "缺少登录凭据" }
        val request = Request.Builder().url(serviceUrl.trimEnd('/') + path)
            .header("x-token", accessToken).header("X-PTT-Server", registration.serverUrl)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(responseBody) }.getOrNull()
            if (!response.isSuccessful || json?.optInt("code") != 20000) {
                throw IOException(json?.optString("message")?.takeIf(String::isNotBlank) ?: "推送注册失败 (${response.code})")
            }
        }
    }
}

class PushRegistrationCoordinator(
    private val store: PushRegistrationStore,
    private val remote: PushRemote,
) {
    private val mutex = Mutex()

    suspend fun activated(registration: PushRegistration, accessToken: String) = mutex.withLock {
        val previous = store.load()
        if (previous != null && (previous.channelUuid != registration.channelUuid || previous.groupId != registration.groupId || previous.serverUrl != registration.serverUrl)) {
            remote.unregister(previous, accessToken)
        }
        remote.register(registration, accessToken)
        store.save(registration)
    }

    suspend fun deactivated(accessToken: String) = mutex.withLock {
        val previous = store.load() ?: return@withLock
        try { remote.unregister(previous, accessToken) } finally { store.save(null) }
    }
}

class SharedPreferencesPushRegistrationStore(context: Context) : PushRegistrationStore {
    private val preferences = context.getSharedPreferences("push_registration", Context.MODE_PRIVATE)

    @Synchronized override fun load(): PushRegistration? {
        val raw = preferences.getString("registration", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            PushRegistration(json.getString("pushToken"), json.getString("serverUrl"), json.getString("channelUuid"),
                json.getString("groupId"), json.getLong("generation"), json.optString("ownSpeaker"), json.optString("ownDmrId"))
        }.getOrNull()
    }

    @Synchronized override fun save(registration: PushRegistration?) {
        val value = registration?.let {
            JSONObject().put("pushToken", it.pushToken).put("serverUrl", it.serverUrl).put("channelUuid", it.channelUuid)
                .put("groupId", it.groupId).put("generation", it.generation).put("ownSpeaker", it.ownSpeaker)
                .put("ownDmrId", it.ownDmrId).toString()
        }
        preferences.edit().apply { if (value == null) remove("registration") else putString("registration", value) }.commit()
    }
}

data class SpeakingAlert(val speaker: String, val speakerName: String, val dmrId: String, val groupId: String, val groupName: String)

class SpeakingPushEvaluator(private val currentRegistration: () -> PushRegistration?) {
    fun evaluate(data: Map<String, String>, generation: Long): SpeakingAlert? {
        val current = currentRegistration() ?: return null
        if (current.generation != generation) return null
        val speaker = data["speaker"]?.trim().orEmpty()
        val dmrId = data["dmrid"]?.trim().orEmpty()
        val groupId = data["group_id"]?.trim().orEmpty()
        if (speaker.isEmpty() || speaker.length > 128 || groupId != current.groupId) return null
        if (speaker.equals(current.ownSpeaker, ignoreCase = true)) return null
        if (dmrId.isNotEmpty() && dmrId == current.ownDmrId) return null
        return SpeakingAlert(speaker, data["speaker_name"]?.trim()?.takeIf(String::isNotEmpty) ?: speaker,
            dmrId, groupId, data["group_name"]?.trim().orEmpty())
    }
}
