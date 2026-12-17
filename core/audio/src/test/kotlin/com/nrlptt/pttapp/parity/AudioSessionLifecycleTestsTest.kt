package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioSessionMode
import com.nrlptt.pttapp.audio.AudioSessionState
import com.nrlptt.pttapp.audio.DmrAudioLifecycleState
import com.nrlptt.pttapp.audio.DmrForegroundAudioAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSessionLifecycleTestsTest {
    @Test fun externalActivationDefersUntilActivated() {
        val state = AudioSessionState()
        state.expectExternalActivation()
        assertTrue(state.shouldDeferAutomaticRestart)
        state.useExternalSession()
        assertTrue(state.externalSessionManaged)
        assertFalse(state.shouldDeferAutomaticRestart)
        state.expectExternalActivation()
        assertFalse(state.shouldDeferAutomaticRestart)
    }

    @Test fun selfManagedClearsPendingExternalState() {
        val state = AudioSessionState()
        state.expectExternalActivation()
        state.useSelfManagedSession()
        assertFalse(state.externalSessionManaged)
        assertFalse(state.shouldDeferAutomaticRestart)
        state.useExternalSession()
        state.expectExternalDeactivation()
        assertTrue(state.shouldDeferAutomaticRestart)
    }

    @Test fun stoppedSessionNeverActivatesForConfigurationChanges() {
        val state = AudioSessionState()
        state.setConferenceMode(true)
        state.upgradeToFullDuplex()
        assertFalse(state.isRunning)
        assertFalse(state.isActive)
        state.start()
        state.stop()
        state.setConferenceMode(false)
        assertFalse(state.isActive)
    }

    @Test fun recoveryRestoresRunningSelfManagedSession() {
        val state = AudioSessionState()
        state.start()
        state.useExternalSession()
        state.recoverSelfManagedSession()
        assertFalse(state.externalSessionManaged)
        assertTrue(state.isRunning)
    }

    @Test fun playbackOnlyCanReturnToFullDuplex() {
        val state = AudioSessionState()
        state.start(playbackOnly = true)
        assertTrue(state.isPlaybackOnly)
        state.setConferenceMode(true)
        state.restart(playbackOnly = true)
        assertTrue(state.isPlaybackOnly)
        state.restart(playbackOnly = false)
        assertFalse(state.isPlaybackOnly)
        assertEquals(AudioSessionMode.FULL_DUPLEX, state.mode)
    }

    @Test fun foregroundDecisionsFollowActualSessionAndRunningState() {
        assertFalse(AudioSessionState.shouldReconfigureOnForeground(true, AudioSessionMode.FULL_DUPLEX, AudioSessionMode.FULL_DUPLEX))
        assertFalse(AudioSessionState.shouldReconfigureOnForeground(false, AudioSessionMode.PLAYBACK_ONLY, AudioSessionMode.FULL_DUPLEX))
        assertTrue(AudioSessionState.shouldReconfigureOnForeground(true, AudioSessionMode.PLAYBACK_ONLY, AudioSessionMode.FULL_DUPLEX))
        assertTrue(AudioSessionState.shouldReconfigureOnForeground(true, AudioSessionMode.FULL_DUPLEX, AudioSessionMode.PLAYBACK_ONLY))
    }

    @Test fun routeRestartOnlySkipsActiveUnchangedOutput() {
        assertFalse(AudioSessionState.shouldRestartForRouteChange(false, true, true))
        assertTrue(AudioSessionState.shouldRestartForRouteChange(false, true, false))
        assertTrue(AudioSessionState.shouldRestartForRouteChange(false, false, false))
        assertTrue(AudioSessionState.shouldRestartForRouteChange(true, true, true))
    }

    @Test fun concurrentStartIsIdempotent() {
        val state = AudioSessionState()
        val threads = List(5) { Thread { state.start() } }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertTrue(state.isRunning)
        state.stop()
        assertFalse(state.isRunning)
    }
}

class DMRAudioLifecycleTestsTest {
    @Test fun inactiveAndBackgroundStopTxWithoutDeactivatingDmr() {
        val state = DmrAudioLifecycleState()
        state.activate()
        state.startPtt()
        state.enterInactive()
        assertFalse(state.isTransmitting)
        assertTrue(state.isActive)
        state.startPtt()
        state.enterBackground()
        assertFalse(state.isTransmitting)
        assertTrue(state.isActive)
    }

    @Test fun foregroundRestartsStoppedPlaybackWithoutRestoringTx() {
        val state = DmrAudioLifecycleState()
        state.activate()
        state.startPtt()
        state.enterBackground()
        assertEquals(DmrForegroundAudioAction.RESTART_PLAYBACK, state.foregroundAction(false))
        assertFalse(state.isTransmitting)
        assertEquals(DmrForegroundAudioAction.NONE, state.foregroundAction(true))
    }

    @Test fun inactiveDmrDoesNotRestartAudio() {
        assertEquals(DmrForegroundAudioAction.NONE, DmrAudioLifecycleState().foregroundAction(false))
    }

    @Test fun managedAudioEngineReportsHealthRecoversAndInjectsInaudibleKeepAliveDither() {
        var healthy = true
        var recoverCalls = 0
        val written = java.util.concurrent.CopyOnWriteArrayList<ShortArray>()
        val latch = java.util.concurrent.CountDownLatch(2)
        val fakePlayer = object : com.nrlptt.pttapp.audio.PcmPlayer {
            override val isHealthy: Boolean get() = healthy
            override fun start() {}
            override fun write(samples: ShortArray) {
                written += samples.copyOf()
                latch.countDown()
                Thread.sleep(5)
            }
            override fun recover() {
                recoverCalls++
                healthy = true
            }
            override fun stop() {}
            override fun close() {}
        }
        val fakeRecorder = object : com.nrlptt.pttapp.audio.PcmRecorder {
            override val audioSessionId: Int = 0
            override fun start() {}
            override fun read(output: ShortArray): Int = 0
            override fun stop() {}
            override fun close() {}
        }
        val engine = com.nrlptt.pttapp.audio.ManagedAudioEngine(
            recorderFactory = { fakeRecorder },
            playerFactory = { fakePlayer },
        )
        engine.silentKeepAliveDither = true
        engine.start()
        assertTrue(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(engine.isPlaybackHealthy())
        // First two silent frames alternate +1 / -1 LSB (zero DC offset) to prevent HAL auto-suspend
        assertEquals(1.toShort(), written[0][0])
        assertEquals((-1).toShort(), written[1][0])
        healthy = false
        assertFalse(engine.isPlaybackHealthy())
        engine.recoverPlayback()
        assertEquals(1, recoverCalls)
        assertTrue(engine.isPlaybackHealthy())
        engine.close()
    }
}
