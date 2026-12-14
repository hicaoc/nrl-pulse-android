package com.nrlptt.pttapp.testing

import com.nrlptt.pttapp.audio.AudioSource
import kotlin.coroutines.EmptyCoroutineContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedFakesTest {
    @Test
    fun transportRecordsExactBytesAndInjectsReceiveAndFailure() {
        val transport = FakeTransport()
        var received = byteArrayOf()
        var failure: Throwable? = null
        transport.start(onBytes = { received = it }, onError = { failure = it })
        val outgoing = byteArrayOf(1, 2, 3, 4)

        transport.send(outgoing)
        transport.inject(byteArrayOf(9, 8))
        transport.injectFailure("closed")

        assertArrayEquals(outgoing, transport.sent.single())
        assertArrayEquals(byteArrayOf(9, 8), received)
        assertEquals("closed", failure?.message)
        transport.close()
        assertFalse(transport.isActive)
        assertTrue(runCatching { transport.send(outgoing) }.isFailure)
    }

    @Test
    fun audioFakeOwnsCapturePlaybackAndRelease() {
        val engine = FakeAudioEngine()
        var captured = byteArrayOf()
        val pcm = byteArrayOf(1, 0, 2, 0)
        engine.startTransmission { captured = it }

        engine.emitCaptured(pcm)
        engine.play(pcm, 16_000, AudioSource.NRL)
        engine.stop(AudioSource.NRL)

        assertTrue(engine.isTransmitting)
        assertArrayEquals(pcm, captured)
        assertEquals(16_000, engine.playbacks.single().sampleRate)
        assertEquals(AudioSource.NRL, engine.stopped.single())
        engine.close()
        assertFalse(engine.isTransmitting)
        assertTrue(engine.closed)
    }

    @Test
    fun dispatcherRunsOnlyWhenDriven() {
        val dispatcher = FakeDispatcher()
        var value = 0
        dispatcher.dispatch(EmptyCoroutineContext, Runnable { value = 1 })
        assertEquals(0, value)

        dispatcher.runCurrent()
        assertEquals(1, value)
    }

    @Test
    fun clockAndGoldenFixturesAreDeterministic() {
        val clock = FakeClock(100)
        clock.advanceBy(25)

        assertEquals(125, clock.nowMillis())
        assertEquals("NRL2", GoldenFixtures.hex("fixtures/nrl-heartbeat.hex").copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertTrue(GoldenFixtures.text("fixtures/aprs-lines.txt").contains("BG4HAM"))
        assertTrue(runCatching { GoldenFixtures.hex("fixtures/missing.hex") }.isFailure)
    }
}
