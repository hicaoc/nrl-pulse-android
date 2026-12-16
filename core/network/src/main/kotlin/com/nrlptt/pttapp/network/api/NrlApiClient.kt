package com.nrlptt.pttapp.network.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ApiResponse(val code: Int, val json: JSONObject)

class NrlApiClient(
    private val baseUrl: String,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    var token: String? = null

    suspend fun call(operation: NrlOperation, body: JSONObject = JSONObject()): ApiResponse = withContext(Dispatchers.IO) {
        val token = token
        if (operation.authenticated && token.isNullOrBlank()) throw ApiError("Authentication required", authenticationFailed = true)
        val request = try {
            Request.Builder().url(baseUrl.trim().trimEnd('/') + operation.path).apply {
                header("Accept", "application/json")
                if (operation.authenticated) {
                    header("x-token", token!!)
                    if (token.startsWith("hamid_pat_")) header("Authorization", "Bearer $token")
                } else if (operation.optionalAuthentication && !token.isNullOrBlank()) {
                    header("x-token", token)
                    if (token.startsWith("hamid_pat_")) header("Authorization", "Bearer $token")
                }
                if (operation.method == "GET") get() else method(operation.method, body.toString().toRequestBody(JSON_TYPE))
            }.build()
        } catch (error: IllegalArgumentException) {
            throw ApiError(error.message ?: "Invalid request URL or header")
        }
        http.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) {
                this@NrlApiClient.token = null
                throw ApiError("Authentication expired", httpStatus = response.code, authenticationFailed = true)
            }
            if (!response.isSuccessful) throw ApiError("HTTP ${response.code}", httpStatus = response.code)
            val json = try {
                JSONObject(response.body?.string().orEmpty().ifEmpty { "{}" })
            } catch (error: org.json.JSONException) {
                throw ApiError("Invalid server JSON response", httpStatus = response.code)
            }
            val code = json.optInt("code")
            if (code != 20000 && code != 60204) {
                val authFailed = code == 401 || code == 403 || code == 50008 || code == 50012 || code == 50014
                if (authFailed) this@NrlApiClient.token = null
                throw ApiError(extractErrorMessage(json, code), code = code, httpStatus = response.code, authenticationFailed = authFailed)
            }
            ApiResponse(code, json)
        }
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        fun defaultHttpClient() = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).writeTimeout(10, TimeUnit.SECONDS)
            .build()

        internal fun extractErrorMessage(json: JSONObject, code: Int): String {
            fun JSONObject.nonBlankString(key: String): String? {
                if (isNull(key)) return null
                return optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            }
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
    }
}
