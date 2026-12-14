package com.nrlptt.pttapp

import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.nrlptt.pttapp.audio.AndroidAudioEngine
import com.nrlptt.pttapp.audio.PttAudioEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class OpusTransmissionTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test fun microphoneProducesOpusPacketsAndStopsCleanly() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val engine = AndroidAudioEngine(context)
            val audio = PttAudioEngine(context, engine)
            val packets = CountDownLatch(3)
            try {
                audio.startOpusTransmission({ packet ->
                    if (packet.size in 1..1500) packets.countDown()
                }, {})
                assertTrue(packets.await(5, TimeUnit.SECONDS))
                audio.stopTransmission()
                assertFalse(audio.isTransmitting)
            } finally {
                audio.close()
            }
        }
    }
}
