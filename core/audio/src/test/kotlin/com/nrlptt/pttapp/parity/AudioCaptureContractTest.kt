package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.ManagedAudioEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioCaptureContractTest {
    @Test(expected = SecurityException::class)
    fun deniedCaptureDoesNotOpenPlayback() {
        var playersCreated = 0
        val engine = ManagedAudioEngine(
            recorderFactory = { throw SecurityException("RECORD_AUDIO denied") },
            playerFactory = {
                playersCreated++
                NoopPlayer()
            },
        )
        try {
            engine.startTransmission {}
        } finally {
            engine.close()
            assertEquals(0, playersCreated)
        }
    }

    @Test fun captureCallbacksStopAtGenerationBoundary() {
        val recorder = BlockingRecorder()
        val frames = mutableListOf<ByteArray>()
        val engine = ManagedAudioEngine({ recorder }, { NoopPlayer() })
        engine.startTransmission { frames += it }
        recorder.offer(ShortArray(160) { 1 })
        Thread.sleep(100)
        engine.stopTransmission()
        val count = frames.size
        recorder.offer(ShortArray(160) { 1 })
        Thread.sleep(100)
        assertEquals(count, frames.size)
        engine.close()
    }
}

private class BlockingRecorder : com.nrlptt.pttapp.audio.PcmRecorder {
    private val queue = java.util.concurrent.LinkedBlockingQueue<ShortArray>()
    override val audioSessionId = 0
    override fun start() {}
    fun offer(samples: ShortArray) { queue.offer(samples) }
    override fun read(output: ShortArray): Int {
        val samples = queue.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS) ?: return 0
        samples.copyInto(output)
        return samples.size
    }
    override fun stop() {}
    override fun close() {}
}


private class NoopPlayer : com.nrlptt.pttapp.audio.PcmPlayer {
    override fun start() {}
    override fun write(samples: ShortArray) {}
    override fun stop() {}
    override fun close() {}
}
