package com.nrlptt.pttapp.network.fmo

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class FmoHttpRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
)

data class FmoHttpResponse(val status: Int, val data: ByteArray)

fun interface FmoHttpTransport {
    suspend fun execute(request: FmoHttpRequest): FmoHttpResponse
}

class OkHttpFmoHttpTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(30, TimeUnit.SECONDS).build(),
) : FmoHttpTransport {
    override suspend fun execute(request: FmoHttpRequest): FmoHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(request.url).method(request.method, request.body?.toRequestBody())
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        client.newCall(builder.build()).execute().use { response ->
            FmoHttpResponse(response.code, response.body?.bytes() ?: ByteArray(0))
        }
    }
}
