package com.nrlptt.pttapp.network

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkSwitchCoordinatorTest {
    @Test fun duplicateCallbacksAreIgnoredAndEveryRealTransitionInvalidatesOldGeneration() {
        var offline = 0
        var online = 0
        val coordinator = NetworkSwitchCoordinator({ offline++ }, { online++ })
        coordinator.onEvent("wifi", "1", true)
        coordinator.onEvent("wifi", "1", true)
        repeat(50) { index ->
            coordinator.onEvent("wifi", "1", false)
            coordinator.onEvent("cell", "0", true)
            assertEquals((index + 1) * 2 + 1L, coordinator.generation)
        }
        assertEquals(50, offline)
        assertEquals(51, online)
    }
}
