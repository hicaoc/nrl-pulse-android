package com.nrlptt.pttapp.nrl

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class NrlBackgroundCoordinator(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val timeoutMs: Long = 6 * 60 * 60 * 1000L,
    private val onTimeout: () -> Unit,
) : AutoCloseable {
    private val lock = Any()
    private var lastActivity = nowMs()
    private var job: Job? = null
    private var generation = 0L

    fun activity() { synchronized(lock) { lastActivity = nowMs() } }

    fun background() {
        val current = synchronized(lock) {
            generation++
            job?.cancel()
            generation
        }
        val scheduled = scope.launch {
            while (true) {
                val remaining = synchronized(lock) { timeoutMs - (nowMs() - lastActivity) }
                if (remaining > 0) delay(remaining)
                val expired = synchronized(lock) {
                    if (generation != current) return@launch
                    nowMs() - lastActivity >= timeoutMs
                }
                if (expired) {
                    runCatching { onTimeout() }
                    break
                }
            }
        }
        synchronized(lock) { if (generation == current) job = scheduled else scheduled.cancel() }
    }

    fun foreground() {
        synchronized(lock) {
            generation++
            job?.cancel()
            job = null
        }
    }

    override fun close() = foreground()
}
