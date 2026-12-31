package com.nrlptt.pttapp.rig

import com.nrlptt.pttapp.rig.driver.civ.CivCodec
import com.nrlptt.pttapp.rig.driver.civ.IcomCivDriver
import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigUserConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IcomCivDriverTest {
    private fun waitUntil(timeoutMs: Long = 1500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(10)
        }
        assertTrue("Condition not met within ${timeoutMs}ms", predicate())
    }

    @Test
    fun ic718SyncsStateFiltersEchoAndHandlesTransceive() {
        val sent = java.util.Collections.synchronizedList(mutableListOf<ByteArray>())
        val config = RigUserConfig(
            selectedProfileId = RigCatalog.ic718.id,
            civAddress = 0x5E,
            controllerAddress = 0xE0,
            pollIntervalMs = 0L,
            filterEcho = true,
        )
        val driver = IcomCivDriver(
            profile = RigCatalog.ic718,
            config = config,
            sendBytes = { bytes -> sent.add(bytes); true },
            pacingMs = 5L,
            responseTimeoutMs = 120L,
        )
        driver.attach()
        waitUntil { sent.isNotEmpty() }

        // Feed exact echo of the first TX frame (19 00) — must be ignored and NOT mark connected.
        driver.onIncomingBytes(sent[0])
        assertEquals(RigConnectionState.CONNECTING, driver.state.value.connection)
        assertTrue(driver.state.value.serialLogs.none { it.direction == "RX" })

        // Feed genuine IC-718 responses.
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x19, byteArrayOf(0x00, 0x5E)))
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x00, CivCodec.encodeFrequencyBcd(7_055_000L)))
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x01, byteArrayOf(0x00))) // LSB
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x15, byteArrayOf(0x01, 0x01))) // SQL open
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x15, byteArrayOf(0x02, 0x01, 0x20))) // S9
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x14, byteArrayOf(0x0A, 0x02, 0x55))) // 100% PWR
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x16, byteArrayOf(0x40, 0x01))) // NR ON
        driver.onIncomingBytes(CivCodec.encodeFrame(0xE0, 0x5E, 0x11, byteArrayOf(0x20))) // ATT 20dB

        val st = driver.state.value
        assertEquals(RigConnectionState.CONNECTED, st.connection)
        assertEquals(0x5E, st.detectedRigId)
        assertEquals(7_055_000L, st.frequencyHz)
        assertEquals("LSB", st.mode)
        assertTrue(st.sqlOpen)
        assertEquals(120, st.sMeterRaw)
        assertEquals("S9", st.sMeterLabel)
        assertEquals(100, st.rfPowerPct)
        assertTrue(st.nrOn)
        assertEquals(0x20, st.attCode)

        driver.close()
    }

    @Test
    fun ic718NeverSendsSoftPttCommand() {
        val sent = java.util.Collections.synchronizedList(mutableListOf<ByteArray>())
        val config = RigUserConfig(
            selectedProfileId = RigCatalog.ic718.id,
            civAddress = 0x5E,
            pttPolicy = RigPttPolicy.CIV_AND_NRL, // even if misconfigured, IC-718 must refuse 1C 00
            pollIntervalMs = 0L,
        )
        val driver = IcomCivDriver(
            profile = RigCatalog.ic718,
            config = config,
            sendBytes = { bytes -> sent.add(bytes); true },
            pacingMs = 5L,
            responseTimeoutMs = 50L,
        )
        driver.attach()
        waitUntil { sent.size >= 1 }
        sent.clear()

        driver.setSoftPtt(true)
        driver.setVoiceTransmitting(true)
        Thread.sleep(80)

        assertFalse(sent.any { frame -> frame.size >= 6 && (frame[4].toInt() and 0xFF) == 0x1C })
        assertFalse(driver.state.value.isTransmitting)
        driver.close()
    }

    @Test
    fun ic7300SupportsSoftPttDualVfoAndWakeupPowerOn() {
        val sent = java.util.Collections.synchronizedList(mutableListOf<ByteArray>())
        val config = RigUserConfig(
            selectedProfileId = RigCatalog.ic7300.id,
            civAddress = 0x94,
            baudRate = 19200,
            pttPolicy = RigPttPolicy.CIV_AND_NRL,
            pollIntervalMs = 0L,
        )
        val driver = IcomCivDriver(
            profile = RigCatalog.ic7300,
            config = config,
            sendBytes = { bytes -> sent.add(bytes); true },
            pacingMs = 2L,
            responseTimeoutMs = 25L,
        )
        driver.attach()
        waitUntil { sent.isNotEmpty() }

        // Dual VFO B response (25 01 <5B BCD>)
        driver.onIncomingBytes(
            CivCodec.encodeFrame(0xE0, 0x94, 0x25, byteArrayOf(0x01) + CivCodec.encodeFrequencyBcd(21_275_000L)),
        )
        assertEquals(21_275_000L, driver.state.value.vfoBHz)

        sent.clear()
        driver.setVoiceTransmitting(true)
        waitUntil(timeoutMs = 3000L) { sent.any { it.containsCmd(0x1C, 0x00, 0x01) } }

        driver.setVoiceTransmitting(false)
        waitUntil(timeoutMs = 3000L) { sent.any { it.containsCmd(0x1C, 0x00, 0x00) } }

        // Power ON sends extended 0xFE wake-up preamble (>= 20 bytes)
        driver.setRigPower(true)
        waitUntil(timeoutMs = 3000L) {
            sent.any { frame ->
                val feCount = frame.takeWhile { it == CivCodec.PREAMBLE }.size
                feCount >= 20 && frame.containsCmd(0x18, 0x01)
            }
        }

        // Toggle & slider smoke test
        driver.setToggle(RigToggleKind.PREAMP, 0x02)
        driver.setSlider(RigSliderKind.RF_POWER, 50)
        waitUntil(timeoutMs = 3000L) { sent.any { it.containsCmd(0x16, 0x02, 0x02) } && sent.any { it.containsCmd(0x14, 0x0A) } }

        driver.close()
    }

    @Test
    fun rapidSetFrequencyCoalescesToLatestAndIgnoresStaleFreqEcho() {
        val sent = mutableListOf<ByteArray>()
        val config = RigUserConfig(
            selectedProfileId = RigCatalog.ic7300.id,
            civAddress = 0x94,
            baudRate = 19200,
            pollIntervalMs = 0L,
        )
        val driver = IcomCivDriver(
            profile = RigCatalog.ic7300,
            config = config,
            sendBytes = { bytes ->
                synchronized(sent) { sent += bytes }
                true
            },
            pacingMs = 20L,
            responseTimeoutMs = 40L,
        )
        driver.attach()
        waitUntil { synchronized(sent) { sent.isNotEmpty() } }
        synchronized(sent) { sent.clear() }

        // Fire 20 rapid frequency changes
        for (i in 1..20) {
            driver.setFrequency(14_200_000L + i * 1_000L)
        }
        val expectedFinalHz = 14_220_000L
        assertEquals(expectedFinalHz, driver.state.value.frequencyHz)

        // Stale 0x00 frame right after user tuning must not overwrite displayed frequency
        driver.onIncomingBytes(
            CivCodec.encodeFrame(0xE0, 0x94, 0x00, CivCodec.encodeFrequencyBcd(14_205_000L)),
        )
        assertEquals(expectedFinalHz, driver.state.value.frequencyHz)

        waitUntil(timeoutMs = 2000L) {
            synchronized(sent) {
                sent.any { frame ->
                    frame.containsCmd(0x05) &&
                        CivCodec.decodeFrequencyBcd(frame.copyOfRange(5, 10)) == expectedFinalHz
                }
            }
        }
        val freqFrames = synchronized(sent) { sent.filter { it.containsCmd(0x05) } }
        assertTrue("Expected coalesced 0x05 frames (< 5), got ${freqFrames.size}", freqFrames.size < 5)
        assertEquals(
            expectedFinalHz,
            CivCodec.decodeFrequencyBcd(freqFrames.last().copyOfRange(5, 10)),
        )

        driver.close()
    }

    private fun ByteArray.containsCmd(cmd: Int, vararg data: Int): Boolean {
        val start = indexOfFirst { it != CivCodec.PREAMBLE }
        if (start < 0 || start + 2 >= size) return false
        if ((this[start + 2].toInt() and 0xFF) != cmd) return false
        for (i in data.indices) {
            if (start + 3 + i >= size) return false
            if ((this[start + 3 + i].toInt() and 0xFF) != data[i]) return false
        }
        return true
    }
}
