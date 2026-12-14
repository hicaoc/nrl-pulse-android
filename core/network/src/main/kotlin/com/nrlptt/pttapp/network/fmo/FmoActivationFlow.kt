package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.security.fmo.FmoIdentity

class FmoActivationFlow(
    val authenticationStore: FmoAuthenticationStore,
    private val activate: suspend (String?) -> FmoIdentity,
) {
    @Volatile var isRequestingCertificate = false; private set
    @Volatile var isLoginPresented = false; private set
    @Volatile var isLoggingIn = false; private set
    @Volatile var activationMessage: String? = null; private set
    @Volatile var activationError: String? = null; private set
    @Volatile var certificateActivationRequiresAuthentication = false; private set
    val authenticatedCallsign: String? get() = authenticationStore.authenticatedCallsign
    val savedUsername: String? get() = authenticationStore.savedUsername

    suspend fun requestCertificate(): FmoIdentity? {
        if (isRequestingCertificate || isLoggingIn) return null
        isRequestingCertificate = true
        activationMessage = null
        activationError = null
        certificateActivationRequiresAuthentication = false
        try {
            val token = try { authenticationStore.loadToken() } catch (error: Throwable) {
                activationError = error.message
                return null
            }
            if (token.isNullOrBlank()) {
                requireLogin("请先登录 www.hamptt.com 后再申请证书")
                return null
            }
            return try {
                val identity = activate(token)
                activationMessage = "证书申请成功：${identity.callsign} / UID ${identity.uid}"
                identity
            } catch (error: FmoActivationException) {
                if (error.requiresAuthentication) requireLogin(error.message.orEmpty()) else activationError = error.message
                null
            } catch (error: Throwable) {
                activationError = error.message
                null
            }
        } finally { isRequestingCertificate = false }
    }

    suspend fun login(username: String, password: String): FmoIdentity? {
        if (isLoggingIn || isRequestingCertificate) return null
        isLoggingIn = true
        activationMessage = null
        activationError = null
        certificateActivationRequiresAuthentication = false
        try {
            authenticationStore.login(username, password)
            isLoggingIn = false
            isLoginPresented = false
            return requestCertificate()
        } catch (error: Throwable) {
            isLoggingIn = false
            isLoginPresented = true
            certificateActivationRequiresAuthentication = error is FmoAuthenticationException && error.requiresAuthentication
            activationError = error.message
            return null
        }
    }

    fun presentLogin() { if (!isLoggingIn) isLoginPresented = true }
    fun dismissLogin() { if (!isLoggingIn) isLoginPresented = false }
    fun logout() {
        authenticationStore.logout()
        activationMessage = null
        activationError = null
        certificateActivationRequiresAuthentication = false
        isLoginPresented = false
    }

    private fun requireLogin(message: String) {
        activationError = message
        authenticationStore.logout()
        certificateActivationRequiresAuthentication = true
        isLoginPresented = true
    }
}
