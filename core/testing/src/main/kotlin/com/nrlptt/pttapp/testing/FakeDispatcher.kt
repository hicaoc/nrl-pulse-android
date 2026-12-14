package com.nrlptt.pttapp.testing

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher

class FakeDispatcher : CoroutineDispatcher() {
    private val tasks = ArrayDeque<Runnable>()
    val taskCount: Int get() = tasks.size

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tasks += block
    }

    fun runCurrent() {
        val pending = tasks.toList()
        tasks.clear()
        pending.forEach(Runnable::run)
    }

    fun advanceUntilIdle() {
        while (tasks.isNotEmpty()) runCurrent()
    }
}
