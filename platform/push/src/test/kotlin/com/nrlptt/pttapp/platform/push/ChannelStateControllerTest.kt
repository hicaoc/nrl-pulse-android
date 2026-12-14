package com.nrlptt.pttapp.platform.push

import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChannelStateControllerTest {
    @Test fun channelIdsAreStableNormalizedAndNamespaced() {
        val first = ChannelIds.nrl(" HTTPS://One.EXAMPLE/ ", 42)
        assertEquals(first, ChannelIds.nrl("https://one.example", 42))
        assertNotEquals(first, ChannelIds.nrl("https://two.example", 42))
        assertNotEquals(ChannelIds.dmr("one.example:62031", 4601), ChannelIds.fmo("one.example:62031"))
        UUID.fromString(first)
    }

    @Test fun switchingStopsLeavesThenJoinsAndRejectsOldCallbacks() = runTest {
        val events = mutableListOf<String>()
        val controller = ChannelStateController(object : ChannelStateController.Delegate {
            override suspend fun stopTransmission() { events += "stop" }
            override suspend fun leave(channel: ChannelDescriptor) { events += "leave:${channel.id}" }
            override suspend fun join(channel: ChannelDescriptor) { events += "join:${channel.id}" }
        }, backgroundScope)
        val one = ChannelDescriptor(ChannelIds.nrl("one", 1), "One")
        val two = ChannelDescriptor(ChannelIds.nrl("one", 2), "Two")
        controller.activate(one)
        val oldGeneration = controller.state.value.generation
        controller.activate(two)
        assertEquals(listOf("stop", "join:${one.id}", "stop", "leave:${one.id}", "join:${two.id}"), events)
        assertFalse(controller.acceptsCallback(oldGeneration, one.id))
        assertTrue(controller.acceptsCallback(controller.state.value.generation, two.id))
        assertFalse(controller.acceptsCallback(controller.state.value.generation, one.id))
    }

    @Test fun repeatedChannelAndNetworkChangesLeaveOneActiveChannel() = runTest {
        val joined = mutableListOf<String>()
        val left = mutableListOf<String>()
        val controller = ChannelStateController(object : ChannelStateController.Delegate {
            override suspend fun stopTransmission() = Unit
            override suspend fun leave(channel: ChannelDescriptor) { left += channel.id }
            override suspend fun join(channel: ChannelDescriptor) { joined += channel.id }
        }, backgroundScope)
        val channels = (0 until 100).map { ChannelDescriptor(ChannelIds.nrl("server", it), "Room $it") }
        channels.forEach { controller.activate(it) }
        advanceUntilIdle()
        assertEquals(100, joined.size)
        assertEquals(99, left.size)
        assertEquals(channels.last(), controller.state.value.active)
        controller.deactivate()
        assertEquals(null, controller.state.value.active)
        assertEquals(100, left.size)
    }

    @Test fun failedJoinHasNoActiveChannel() = runTest {
        val controller = ChannelStateController(object : ChannelStateController.Delegate {
            override suspend fun stopTransmission() = Unit
            override suspend fun leave(channel: ChannelDescriptor) = Unit
            override suspend fun join(channel: ChannelDescriptor) { error("offline") }
        }, backgroundScope)
        val channel = ChannelDescriptor("id", "room")
        assertFalse(runCatching { controller.activate(channel) }.isSuccess)
        assertEquals(null, controller.state.value.active)
        assertFalse(controller.acceptsCallback(controller.state.value.generation, "id"))
    }

    @Test fun mediaButtonDuplicateDownAndRepeatedEventsOnlyStartOnce() {
        val starts = mutableListOf<Long>()
        var stops = 0
        val gate = MediaButtonPttGate(onStart = starts::add, onStop = { stops++ })
        assertTrue(gate.onKey(isDown = true, eventTimeMs = 100, repeatCount = 0))
        assertFalse(gate.onKey(isDown = true, eventTimeMs = 100, repeatCount = 0))
        assertFalse(gate.onKey(isDown = true, eventTimeMs = 120, repeatCount = 1))
        assertTrue(gate.onKey(isDown = false, eventTimeMs = 200, repeatCount = 0))
        assertFalse(gate.onKey(isDown = false, eventTimeMs = 200, repeatCount = 0))
        gate.onKey(isDown = true, eventTimeMs = 300, repeatCount = 0)
        gate.cancel()
        assertEquals(listOf(100L, 300L), starts)
        assertEquals(2, stops)
    }

    @Test fun callRingingAndFocusLossStopWithoutAutomaticRestart() {
        var stops = 0
        val calls = IncomingCallController(onStop = { stops++ })
        calls.onCallState(CallState.RINGING)
        calls.onCallState(CallState.OFFHOOK)
        calls.onCallState(CallState.IDLE)
        calls.onAudioFocus(FocusChange.LOSS_TRANSIENT)
        calls.onAudioFocus(FocusChange.LOSS)
        calls.onAudioFocus(FocusChange.GAIN)
        assertEquals(4, stops)
    }
}
