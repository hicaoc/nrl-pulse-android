package com.nrlptt.pttapp.platform.push

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushTokenRepositoryTest {
    @Test fun registerUsesAndroidContractAndUnregisterUsesChannel() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("{\"code\":20000}"))
        server.enqueue(MockResponse().setBody("{\"code\":20000}"))
        server.start()
        try {
            val repository = HttpPushTokenRepository(server.url("/").toString())
            val registration = PushRegistration("fcm-token", "https://ptt.example", "channel-id", "42", 7, "N0CALL", "123")
            repository.register(registration, "access-token")
            repository.unregister(registration, "access-token")
            val register = server.takeRequest()
            assertEquals("/push/token/register", register.path)
            assertEquals("access-token", register.getHeader("x-token"))
            assertEquals("https://ptt.example", register.getHeader("X-PTT-Server"))
            val body = JSONObject(register.body.readUtf8())
            assertEquals("fcm-token", body.getString("push_token"))
            assertEquals("channel-id", body.getString("channel_uuid"))
            assertEquals("42", body.getString("group_id"))
            assertEquals("android", body.getString("platform"))
            val unregister = server.takeRequest()
            assertEquals("/push/token/unregister", unregister.path)
            assertEquals("channel-id", JSONObject(unregister.body.readUtf8()).getString("channel_uuid"))
        } finally { server.shutdown() }
    }

    @Test fun refreshSwitchAndLogoutMaintainRemoteRegistration() = runTest {
        val remote = FakePushRemote()
        val store = MemoryPushRegistrationStore()
        val coordinator = PushRegistrationCoordinator(store, remote)
        val first = registration("token-1", "1", 1)
        coordinator.activated(first, "access")
        coordinator.activated(first.copy(pushToken = "token-2"), "access")
        coordinator.activated(first.copy(pushToken = "token-2", groupId = "2", channelUuid = "channel-2", generation = 2), "access")
        coordinator.deactivated("access")
        assertEquals(listOf("register:token-1:1", "register:token-2:1", "unregister:channel-1", "register:token-2:2", "unregister:channel-2"), remote.calls)
        assertNull(store.load())
    }

    @Test fun speakingPayloadRequiresCurrentGenerationGroupAndAnotherSpeaker() {
        val current = registration("token", "42", 8)
        val evaluator = SpeakingPushEvaluator { current }
        val valid = mapOf("speaker" to "BG1AA", "speaker_name" to "BG1AA", "dmrid" to "46001", "group_id" to "42", "group_name" to "China")
        assertEquals("BG1AA", evaluator.evaluate(valid, current.generation)?.speakerName)
        assertNull(evaluator.evaluate(valid + ("speaker" to "N0CALL"), current.generation))
        assertNull(evaluator.evaluate(valid + ("dmrid" to "123"), current.generation))
        assertNull(evaluator.evaluate(valid + ("group_id" to "43"), current.generation))
        assertNull(evaluator.evaluate(valid, current.generation + 1))
        assertNull(evaluator.evaluate(valid - "speaker", current.generation))
    }

    private fun registration(token: String, group: String, generation: Long) = PushRegistration(token, "https://ptt.example", "channel-$group", group, generation, "N0CALL", "123")
}

private class FakePushRemote : PushRemote {
    val calls = mutableListOf<String>()
    override suspend fun register(registration: PushRegistration, accessToken: String) { calls += "register:${registration.pushToken}:${registration.groupId}" }
    override suspend fun unregister(registration: PushRegistration, accessToken: String) { calls += "unregister:${registration.channelUuid}" }
}

private class MemoryPushRegistrationStore : PushRegistrationStore {
    private var value: PushRegistration? = null
    override fun load(): PushRegistration? = value
    override fun save(registration: PushRegistration?) { value = registration }
}
