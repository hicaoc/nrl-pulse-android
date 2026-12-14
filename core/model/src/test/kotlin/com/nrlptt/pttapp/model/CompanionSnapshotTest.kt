package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionSnapshotTest {
    @Test fun networkSpeakerTxRxDisplayAcrossNrlDmrFmo() {
        CompanionNetwork.entries.forEach { network ->
            val snapshot = CompanionSnapshot(network = network, destination = "Room", speaker = "N0CALL", connection = CompanionConnection.CONNECTED)
            assertTrue(snapshot.title.contains(network.name))
            assertEquals("Connected", snapshot.subtitle)
            assertTrue(snapshot.copy(isReceiving = true).subtitle.contains("N0CALL"))
            assertEquals("Transmitting", snapshot.copy(isTransmitting = true).subtitle)
            assertTrue(snapshot.copy(isTransmitting = true, isReceiving = true).subtitle.contains("Full duplex"))
        }
    }
    @Test fun actionValidationRejectsExpiredWrongTokenGenerationAndDisconnectedTalk() {
        val snapshot = CompanionSnapshot(connection = CompanionConnection.CONNECTED, generation = 2, updatedAt = 1000, actionToken = "secret", actionExpiresAt = 5000)
        assertTrue(WidgetActionValidator.validate(snapshot, CompanionAction.Talk, "secret", 2, 2000))
        assertFalse(WidgetActionValidator.validate(snapshot, CompanionAction.Talk, "wrong", 2, 2000))
        assertFalse(WidgetActionValidator.validate(snapshot, CompanionAction.Talk, "secret", 1, 2000))
        assertFalse(WidgetActionValidator.validate(snapshot, CompanionAction.Talk, "secret", 2, 6000))
        assertFalse(WidgetActionValidator.validate(snapshot.copy(connection = CompanionConnection.DISCONNECTED), CompanionAction.Talk, "secret", 2, 2000))
        assertTrue(WidgetActionValidator.shouldStopStaleTransmission(snapshot.copy(isTransmitting = true), 3))
    }
    @Test fun updateGateThrottlesDuplicateAndAllowsStateChanges() {
        val gate = CompanionUpdateGate(250)
        val snapshot = CompanionSnapshot(destination = "Room")
        assertTrue(gate.shouldUpdate(snapshot, 1000))
        assertFalse(gate.shouldUpdate(snapshot, 1100))
        assertTrue(gate.shouldUpdate(snapshot.copy(speaker = "N0CALL"), 1300))
    }
}
