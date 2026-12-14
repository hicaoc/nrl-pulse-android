package com.nrlptt.pttapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nrlptt.pttapp.audio.MultipartyMixer
import com.nrlptt.pttapp.codec.NativeOpusCodec
import com.nrlptt.pttapp.codec.OpusRecording
import com.nrlptt.pttapp.conference.SfuAudioReceiver
import com.nrlptt.pttapp.conference.SfuRecordTracker
import com.nrlptt.pttapp.network.NrlSession
import com.nrlptt.pttapp.protocol.NrlPacketType
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SfuThreeClientVoiceTest {
    @Test fun threeNativeOpusClientsMixAndRecordIndependentlyOverUdp() {
        val relay = SfuUdpRelay()
        val senders = listOf("ALPHA", "BRAVO", "CHARLY").map { NrlSession() to it }
        val listener = NrlSession()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val speakers = ConcurrentHashMap.newKeySet<String>()
        val decoded = CountDownLatch(3)
        val mixedAudio = CountDownLatch(2)
        val mixer = MultipartyMixer(output = { samples, _, _ -> if (samples.isNotEmpty()) mixedAudio.countDown() })
        val receiver = SfuAudioReceiver(sink = { speaker, samples ->
            if (samples.isNotEmpty() && speakers.add(speaker)) decoded.countDown()
            mixer.write(speaker, samples)
        })
        val records = SfuRecordTracker()
        try {
            senders.forEach { (session, callsign) -> session.connect("127.0.0.1", relay.port, callsign, 1) }
            listener.connect("127.0.0.1", relay.port, "LISTENER", 9)
            scope.launch {
                listener.events.collect { packet ->
                    if (packet.type == NrlPacketType.OPUS) {
                        assertTrue(packet.payload.isNotEmpty())
                        val now = System.currentTimeMillis()
                        receiver.accept(packet, now)
                        records.accept(packet, now)
                    }
                }
            }
            mixer.start()
            awaitSfu { relay.clients.size == 4 }
            senders.forEachIndexed { index, (session, _) ->
                val token = kotlinx.coroutines.runBlocking { session.requestPtt { true } }!!
                NativeOpusCodec().use { codec ->
                    repeat(2) { frame ->
                        val pcm = ShortArray(320) { ((index + 1) * 100 + frame * 20).toShort() }
                        session.sendOpusFrame(token, codec.encode(pcm))
                    }
                }
            }
            val deadline = System.currentTimeMillis() + 5000
            while ((decoded.count > 0 || mixedAudio.count > 0) && System.currentTimeMillis() < deadline) {
                receiver.tick(System.currentTimeMillis())
                Thread.sleep(10)
            }
            assertTrue(decoded.await(0, TimeUnit.MILLISECONDS))
            val mixCompleted = mixedAudio.await(2, TimeUnit.SECONDS)
            assertTrue("Mixer queues: ${mixer.queueDepthSnapshot()}", mixCompleted)
            assertEquals(setOf("ALPHA-1", "BRAVO-1", "CHARLY-1"), speakers)
            val completed = records.finishIdle(System.currentTimeMillis() + 1000)
            assertEquals(3, completed.size)
            completed.forEach { assertEquals(2, OpusRecording.frames(it.audio).size) }
            senders.forEach { (session, _) -> session.disconnect() }
        } finally {
            receiver.close()
            records.reset()
            mixer.close()
            scope.cancel()
            senders.forEach { (session, _) -> session.close() }
            listener.close()
            relay.close()
        }
    }

    private fun awaitSfu(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 4000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(condition())
    }
}

private class SfuUdpRelay {
    private val socket = DatagramSocket(0, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 100 }
    val port = socket.localPort
    val clients = ConcurrentHashMap.newKeySet<InetSocketAddress>()
    @Volatile private var running = true
    private val thread = thread(isDaemon = true, name = "sfu-test-relay") {
        while (running) {
            try {
                val packet = DatagramPacket(ByteArray(4096), 4096)
                socket.receive(packet)
                val source = InetSocketAddress(packet.address, packet.port)
                clients += source
                val bytes = packet.data.copyOf(packet.length)
                clients.filter { it != source }.forEach { target ->
                    socket.send(DatagramPacket(bytes, bytes.size, target.address, target.port))
                }
            } catch (_: java.net.SocketTimeoutException) {
            } catch (_: Exception) {
                if (!running) break
            }
        }
    }
    fun close() {
        running = false
        socket.close()
        thread.join(500)
    }
}
