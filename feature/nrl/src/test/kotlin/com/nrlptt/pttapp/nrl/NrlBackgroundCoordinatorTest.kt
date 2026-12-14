package com.nrlptt.pttapp.nrl

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NrlBackgroundCoordinatorTest {
    @Test fun sixHoursWithoutActivityDisconnectsAndActivityExtendsDeadline() = runTest {
        var timeouts = 0
        var clock = 0L
        val coordinator = NrlBackgroundCoordinator(TestScope(testScheduler), nowMs = { clock }, onTimeout = { timeouts++ })
        coordinator.background()
        clock = 6 * 60 * 60 * 1000L - 1000
        advanceTimeBy(6 * 60 * 60 * 1000L - 1000)
        runCurrent()
        coordinator.activity()
        clock += 1000
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(0, timeouts)
        clock += 6 * 60 * 60 * 1000L
        advanceTimeBy(6 * 60 * 60 * 1000L)
        runCurrent()
        assertEquals(1, timeouts)
    }

    @Test fun foregroundCancelsTimeoutAcrossRepeatedCycles() = runTest {
        var timeouts = 0
        val coordinator = NrlBackgroundCoordinator(TestScope(testScheduler), onTimeout = { timeouts++ })
        repeat(100) {
            coordinator.background()
            advanceTimeBy(1000)
            coordinator.foreground()
        }
        advanceTimeBy(7 * 60 * 60 * 1000L)
        runCurrent()
        assertEquals(0, timeouts)
    }
}
