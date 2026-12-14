package com.nrlptt.pttapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nrlptt.pttapp.codec.G711Codec
import com.nrlptt.pttapp.codec.NativeOpusCodec
import com.nrlptt.pttapp.codec.TailToneEncoder
import com.nrlptt.pttapp.nrl.NrlAudioReceiver
import com.nrlptt.pttapp.network.NrlSession
import com.nrlptt.pttapp.protocol.NrlPacketType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class NrlTwoClientVoiceTest {
    @Test fun g711AndOpusVoiceWithTailToneCrossRealUdpAndJitter() {
        verify(false)
        verify(true)
    }

    private fun verify(opus: Boolean) {
        val relay = UdpRelay()
        val sender = NrlSession()
        val receiverSession = NrlSession()
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val played = CountDownLatch(3)
        val receiver = NrlAudioReceiver(sink = { samples, rate ->
            if ((opus && rate == 16000) || (!opus && rate == 8000)) {
                if (samples.isNotEmpty()) played.countDown()
            }
        })
        try {
            sender.connect("127.0.0.1", relay.port, "SENDER", 1)
            receiverSession.connect("127.0.0.1", relay.port, "LISTENER", 2)
            receiverScope.launch {
                receiverSession.events.collect { packet ->
                    if (packet.type in setOf(NrlPacketType.VOICE, NrlPacketType.OPUS)) receiver.accept(packet)
                }
            }
            awaitCondition { relay.clients.size == 2 }
            val token = kotlinx.coroutines.runBlocking { sender.requestPtt { true } }!!
            val tone = ShortArray(320) { if (it % 2 == 0) 100 else -100 }
            val frames = if (opus) NativeOpusCodec().use { codec ->
                listOf(codec.encode(ShortArray(320) { 200 }), codec.encode(ShortArray(320) { 300 })) +
                    TailToneEncoder.framesOpus(tone, codec)
            } else {
                val codec = G711Codec()
                listOf(codec.encode(ShortArray(160) { 200 }), codec.encode(ShortArray(160) { 300 })) +
                    TailToneEncoder.framesG711(tone, 16000)
            }
            frames.forEach { frame ->
                if (opus) sender.sendOpusFrame(token, frame) else sender.sendVoiceFrame(token, frame)
            }
            val deadline = System.currentTimeMillis() + 5000
            while (played.count > 0 && System.currentTimeMillis() < deadline) {
                receiver.tick()
                Thread.sleep(10)
            }
            assertTrue("No audio decoded for opus=$opus", played.await(0, TimeUnit.MILLISECONDS))
            sender.stopPtt(token)
        } finally {
            receiver.close()
            receiverScope.cancel()
            sender.close()
            receiverSession.close()
            relay.close()
        }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 4000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(condition())
    }
}

internal class UdpRelay(private val echoToSender: Boolean = false) {
    private val socket = DatagramSocket(0, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 100 }
    val port = socket.localPort
    val clients = ConcurrentHashMap.newKeySet<InetSocketAddress>()
    @Volatile private var running = true
    private val thread = thread(isDaemon = true, name = "nrl-test-relay") {
        while (running) {
            try {
                val packet = DatagramPacket(ByteArray(4096), 4096)
                socket.receive(packet)
                val source = InetSocketAddress(packet.address, packet.port)
                clients += source
                val bytes = packet.data.copyOf(packet.length)
                clients.filter { echoToSender || it != source }.forEach { target ->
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
