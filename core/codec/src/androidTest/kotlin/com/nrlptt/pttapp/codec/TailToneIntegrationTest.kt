package com.nrlptt.pttapp.codec

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TailToneIntegrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun customAudioOpusAndAmbeEncodingMatchesFrameContracts() {
        val samples = ShortArray(1601) { (it * 17).toShort() }
        NativeOpusCodec().use { encoder ->
            val frames = TailToneEncoder.framesOpus(samples, encoder)
            assertEquals(kotlin.math.ceil(samples.size / 320.0).toInt(), frames.size)
            NativeOpusCodec(decoderOnly = true).use { decoder ->
                frames.forEach { assertEquals(320, decoder.decode(it).size) }
            }
        }
        NativeAmbePlusCodec().use { encoder ->
            val frames = TailToneEncoder.ambeFrames(ShortArray(161) { 1000 }, encoder)
            assertEquals(2, frames.size)
            assertTrue(frames.all { it.size == 9 })
            NativeAmbePlusCodec().use { decoder -> assertEquals(160, decoder.decode(frames[0]).size) }
        }
    }

    @Test fun mediaImporterConvertsWavToMono16kPcm() {
        val expected = ShortArray(1600) { (it * 7).toShort() }
        val file = File(context.cacheDir, "tone.wav")
        file.writeBytes(WavExporter.data(expected))

        val decoded = MediaAudioImporter.decode(context, Uri.fromFile(file))

        assertArrayEquals(expected, decoded)
    }

    @Test fun mediaImporterDecodesCompressedAacAudio() {
        val samples = ShortArray(3200) { (kotlin.math.sin(it * 0.1) * 8000).toInt().toShort() }
        val file = AacFixture.create(context, samples)

        val decoded = MediaAudioImporter.decode(context, Uri.fromFile(file))

        assertTrue(decoded.size >= 1600)
        assertTrue(decoded.any { it != 0.toShort() })
    }

    @Test fun wavShareCreatesReadableContentIntent() {
        val samples = shortArrayOf(0, 1, -1, 32767, -32768, 12345)
        val intent = TailToneShare.createIntent(context, samples, "shared.wav")
        assertEquals(Intent.ACTION_SEND, intent.action)
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertArrayEquals(WavExporter.data(samples), bytes)
    }
}
