package com.nrlptt.pttapp.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrPttGuardTest {
    @Test fun rejectsStoppedEnginePlaybackOnlyAndUnauthenticatedConnection() {
        assertFalse(DmrPttGuard.canStart(false, false, HomebrewConnectionState.CONNECTED, false))
        assertFalse(DmrPttGuard.canStart(true, true, HomebrewConnectionState.CONNECTED, false))
        assertFalse(DmrPttGuard.canStart(true, false, HomebrewConnectionState.CONFIGURING, false))
        assertFalse(DmrPttGuard.canStart(true, false, HomebrewConnectionState.CONNECTED, true))
    }

    @Test fun acceptsRunningFullDuplexAuthenticatedIdleSession() {
        assertTrue(DmrPttGuard.canStart(true, false, HomebrewConnectionState.CONNECTED, false))
    }
}
