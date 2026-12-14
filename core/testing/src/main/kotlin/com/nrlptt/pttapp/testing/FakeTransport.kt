package com.nrlptt.pttapp.testing

import com.nrlptt.pttapp.network.ByteTransport

class FakeTransport : ByteTransport {
    private var onBytes: ((ByteArray) -> Unit)? = null
    private var onError: ((Throwable) -> Unit)? = null
    private val sentData = mutableListOf<ByteArray>()
    val sent: List<ByteArray> get() = sentData.map { it.copyOf() }
    override var isActive: Boolean = false
        private set

    override fun start(onBytes: (ByteArray) -> Unit, onError: (Throwable) -> Unit) {
        this.onBytes = onBytes
        this.onError = onError
        isActive = true
    }

    override fun send(data: ByteArray) {
        check(isActive) { "Transport is closed" }
        sentData += data.copyOf()
    }

    fun inject(data: ByteArray) {
        check(isActive) { "Transport is closed" }
        onBytes?.invoke(data.copyOf())
    }

    fun injectFailure(message: String) {
        check(isActive) { "Transport is closed" }
        onError?.invoke(IllegalStateException(message))
    }

    override fun close() {
        isActive = false
        onBytes = null
        onError = null
    }
}
