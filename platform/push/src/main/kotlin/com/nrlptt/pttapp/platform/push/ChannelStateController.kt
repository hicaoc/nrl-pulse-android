package com.nrlptt.pttapp.platform.push

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ChannelDescriptor(val id: String, val name: String)
data class ChannelState(val active: ChannelDescriptor? = null, val generation: Long = 0)

object ChannelIds {
    fun nrl(server: String, groupId: Int): String = make("nrl", server, groupId.toString())
    fun dmr(server: String, talkgroup: Long): String = make("dmr", server, talkgroup.toString())
    fun fmo(server: String): String = make("fmo", server)

    private fun make(network: String, vararg identifiers: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(network.toByteArray(Charsets.UTF_8))
        identifiers.forEach { identifier ->
            val value = identifier.trim().lowercase(Locale.ROOT).trimEnd('/').toByteArray(Charsets.UTF_8)
            digest.update(ByteBuffer.allocate(4).putInt(value.size).array())
            digest.update(value)
        }
        val bytes = digest.digest().copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val buffer = ByteBuffer.wrap(bytes)
        return UUID(buffer.long, buffer.long).toString()
    }
}

class ChannelStateController(
    private val delegate: Delegate,
    private val scope: CoroutineScope,
) {
    interface Delegate {
        suspend fun stopTransmission()
        suspend fun leave(channel: ChannelDescriptor)
        suspend fun join(channel: ChannelDescriptor)
    }

    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(ChannelState())
    val state = mutableState.asStateFlow()

    suspend fun activate(channel: ChannelDescriptor) = withContext(scope.coroutineContext) {
        require(channel.id.isNotBlank() && channel.name.isNotBlank())
        mutex.withLock {
            val previous = mutableState.value
            mutableState.value = ChannelState(generation = previous.generation + 1)
            delegate.stopTransmission()
            previous.active?.let { delegate.leave(it) }
            delegate.join(channel)
            mutableState.value = ChannelState(channel, previous.generation + 1)
        }
    }

    suspend fun deactivate() = withContext(scope.coroutineContext) {
        mutex.withLock {
            val previous = mutableState.value
            mutableState.value = ChannelState(generation = previous.generation + 1)
            delegate.stopTransmission()
            previous.active?.let { delegate.leave(it) }
        }
    }

    fun acceptsCallback(generation: Long, channelId: String): Boolean {
        val current = mutableState.value
        return current.active?.id == channelId && current.generation == generation
    }
}

class MediaButtonPttGate(
    private val onStart: (Long) -> Unit,
    private val onStop: () -> Unit,
) {
    private var pressed = false
    private var lastDownTime = Long.MIN_VALUE

    @Synchronized fun onKey(isDown: Boolean, eventTimeMs: Long, repeatCount: Int): Boolean {
        if (isDown) {
            if (pressed || repeatCount > 0 || eventTimeMs == lastDownTime) return false
            pressed = true
            lastDownTime = eventTimeMs
            onStart(eventTimeMs)
            return true
        }
        if (!pressed) return false
        pressed = false
        onStop()
        return true
    }

    @Synchronized fun cancel() {
        if (!pressed) return
        pressed = false
        onStop()
    }
}

enum class CallState { RINGING, OFFHOOK, IDLE }
enum class FocusChange { LOSS, LOSS_TRANSIENT, GAIN }

class IncomingCallController(private val onStop: () -> Unit) {
    fun onCallState(state: CallState) {
        if (state != CallState.IDLE) onStop()
    }

    fun onAudioFocus(change: FocusChange) {
        if (change != FocusChange.GAIN) onStop()
    }
}
