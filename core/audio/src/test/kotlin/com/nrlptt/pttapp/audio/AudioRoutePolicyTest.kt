package com.nrlptt.pttapp.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRoutePolicyTest {
    @Test fun hfpUsesMediaStandbyWhenIdleAndSwitchesToScoOnRxOrTx() {
        val standby = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_HFP,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = false,
            isReceivingAudio = false,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_A2DP, standby.playbackRouteType)
        assertTrue(standby.useMediaStream)

        val receiving = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_HFP,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = false,
            isReceivingAudio = true,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_HFP, receiving.playbackRouteType)
        assertFalse(receiving.useMediaStream)

        val receivingHfpOnly = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_HFP,
            hasA2dp = false,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = false,
            isReceivingAudio = true,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_HFP, receivingHfpOnly.playbackRouteType)
        assertFalse(receivingHfpOnly.useMediaStream)

        val transmitting = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_HFP,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = true,
            isReceivingAudio = false,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_HFP, transmitting.playbackRouteType)
        assertFalse(transmitting.useMediaStream)
    }

    @Test fun speakerAndWiredStayInMediaStreamWhenAvrcpPreferred() {
        val speakerIdle = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.SPEAKER,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = false,
        )
        assertEquals(AudioOutputRoute.SPEAKER, speakerIdle.playbackRouteType)
        assertTrue(speakerIdle.useMediaStream)

        val wiredTx = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.WIRED_HEADSET,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = true,
            isTransmitting = true,
        )
        assertEquals(AudioOutputRoute.WIRED_HEADSET, wiredTx.playbackRouteType)
        assertTrue(wiredTx.useMediaStream)
    }

    @Test fun defaultBehaviorWithoutAvrcpPreferenceIsUnchanged() {
        val hfp = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_HFP,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = false,
            isTransmitting = false,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_HFP, hfp.playbackRouteType)
        assertFalse(hfp.useMediaStream)

        val a2dp = AudioRoutePolicy.resolveStreamDecision(
            effectiveType = AudioOutputRoute.BLUETOOTH_A2DP,
            hasA2dp = true,
            isBleSpeaker = false,
            preferAvrcpStandby = false,
            isTransmitting = true,
        )
        assertEquals(AudioOutputRoute.BLUETOOTH_A2DP, a2dp.playbackRouteType)
        assertTrue(a2dp.useMediaStream)
    }
}
