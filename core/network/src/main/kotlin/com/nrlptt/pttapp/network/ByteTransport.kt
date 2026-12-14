package com.nrlptt.pttapp.network

interface ByteTransport {
    val isActive: Boolean
    fun start(onBytes: (ByteArray) -> Unit, onError: (Throwable) -> Unit)
    fun send(data: ByteArray)
    fun close()
}
