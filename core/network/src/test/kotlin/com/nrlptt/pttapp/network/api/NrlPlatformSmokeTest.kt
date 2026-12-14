package com.nrlptt.pttapp.network.api

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class NrlPlatformSmokeTest {
    @Test fun publicPlatformListIsReadable() = runTest {
        assumeTrue("Opt in with NRL_PRODUCTION_SMOKE=true", System.getenv("NRL_PRODUCTION_SMOKE") == "true")
        val response = NrlApiClient("https://nrlptt.com").call(NrlOperation.PLATFORM_LIST)
        assertTrue(ApiModels.items(response.json).isNotEmpty())
    }
}
