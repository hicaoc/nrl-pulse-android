package com.nrlptt.pttapp.auth

import android.content.Context
import com.nrlptt.pttapp.network.api.NrlManagementRepository
import com.nrlptt.pttapp.network.api.NrlOperation
import com.nrlptt.pttapp.security.ServerCredentialStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AuthSession(val host: String, val token: String?, val username: String, val guest: Boolean = false, val ssid: Int = 115)

interface AuthStorage {
    fun isConsentAccepted(): Boolean
    fun acceptConsent()
    fun guest(): AuthSession?
    fun saveGuest(session: AuthSession)
    fun clearGuest()
}

class AuthRepository(
    val clients: (String) -> NrlManagementRepository,
    val credentials: ServerCredentialStore,
    private val storage: AuthStorage,
) {
    private val mutableSession = MutableStateFlow<AuthSession?>(null)
    val session = mutableSession.asStateFlow()

    suspend fun login(host: String, username: String, password: String, remember: Boolean): AuthSession {
        requireConsent()
        val response = clients(host).login(username, password)
        val token = response.json.getJSONObject("data").getString("token")
        require(token.isNotBlank())
        credentials.saveToken(host, token)
        credentials.saveLogin(host, username, password, remember)
        storage.clearGuest()
        return AuthSession(host, token, username).also { mutableSession.value = it }
    }

    fun restore(host: String): AuthSession? {
        storage.guest()?.takeIf { it.host == host }?.let {
            mutableSession.value = it
            return it
        }
        val token = runCatching { credentials.token(host) }.getOrElse {
            runCatching { credentials.clear(host) }
            null
        } ?: run { mutableSession.value = null; return null }
        val username = runCatching { credentials.username(host) }.getOrNull().orEmpty()
        val session = AuthSession(host, token, username)
        mutableSession.value = session
        return session
    }

    fun guest(host: String, callsign: String, ssid: Int): AuthSession {
        requireConsent()
        require(callsign.isNotBlank() && ssid in 1..255)
        return AuthSession(host, null, callsign.uppercase(), guest = true, ssid = ssid).also {
            storage.saveGuest(it)
            mutableSession.value = it
        }
    }

    fun logout(host: String) {
        credentials.clear(host)
        if (storage.guest()?.host == host) storage.clearGuest()
        if (mutableSession.value?.host == host) mutableSession.value = null
    }

    fun expire(host: String) {
        credentials.clearToken(host)
        if (mutableSession.value?.host == host) mutableSession.value = null
    }

    fun acceptConsent() = storage.acceptConsent()
    private fun requireConsent() { check(storage.isConsentAccepted()) { "Legal consent is required" } }
}

class SharedPreferencesAuthStorage(context: Context) : AuthStorage {
    private val preferences = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    override fun isConsentAccepted() = preferences.getBoolean("consent", false)
    override fun acceptConsent() { preferences.edit().putBoolean("consent", true).apply() }
    override fun guest(): AuthSession? {
        val host = preferences.getString("guest_host", null) ?: return null
        val callsign = preferences.getString("guest_callsign", null) ?: return null
        return AuthSession(host, null, callsign, true, preferences.getInt("guest_ssid", 1))
    }
    override fun saveGuest(session: AuthSession) {
        preferences.edit().putString("guest_host", session.host).putString("guest_callsign", session.username)
            .putInt("guest_ssid", session.ssid).apply()
    }
    override fun clearGuest() { preferences.edit().remove("guest_host").remove("guest_callsign").remove("guest_ssid").apply() }
}
