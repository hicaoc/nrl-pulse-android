package com.nrlptt.pttapp.network.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NrlManagementRepositoryTest {
    @Test fun deviceMutationQueriesThenSendsEveryFieldBack() = runTest {
        val calls = mutableListOf<NrlOperation>()
        val repository = NrlManagementRepository({ operation, _ ->
            calls += operation
            ApiResponse(20000, JSONObject("{\"data\":{\"items\":[{\"callsign\":\"N0CALL\",\"ssid\":1,\"future\":9}]}}"))
        })
        val result = repository.mutateDevice(JSONObject().put("callsign", "N0CALL")) { it.put("muted", 1) }
        assertEquals(listOf(NrlOperation.DEVICE_QUERY, NrlOperation.DEVICE_UPDATE), calls)
        assertEquals(9, result.getInt("future"))
        assertEquals(1, result.getInt("muted"))
    }

    @Test fun deviceMutationHandlesSingleObjectDataAndMyDevicesFallback() = runTest {
        val singleRepo = NrlManagementRepository({ operation, _ ->
            when (operation) {
                NrlOperation.DEVICE_QUERY -> ApiResponse(20000, JSONObject("{\"data\":{\"callsign\":\"BG4HAM\",\"ssid\":115,\"group_id\":1}}"))
                else -> ApiResponse(20000, JSONObject("{\"code\":20000}"))
            }
        })
        val updated = singleRepo.mutateDevice(JSONObject().put("callsign", "BG4HAM").put("ssid", 115)) { it.put("group_id", 2) }
        assertEquals(2, updated.getInt("group_id"))

        val fallbackCalls = mutableListOf<NrlOperation>()
        val fallbackRepo = NrlManagementRepository({ operation, _ ->
            fallbackCalls += operation
            when (operation) {
                NrlOperation.DEVICE_QUERY -> ApiResponse(20000, JSONObject("{\"data\":{}}"))
                NrlOperation.MY_DEVICES -> ApiResponse(20000, JSONObject("{\"data\":[{\"callsign\":\"BG4HAM\",\"ssid\":115,\"group_id\":1}]}"))
                else -> ApiResponse(20000, JSONObject("{\"code\":20000}"))
            }
        })
        val fallbackUpdated = fallbackRepo.mutateDevice(JSONObject().put("callsign", "BG4HAM").put("ssid", 115)) { it.put("group_id", 3) }
        assertEquals(listOf(NrlOperation.DEVICE_QUERY, NrlOperation.MY_DEVICES, NrlOperation.DEVICE_UPDATE), fallbackCalls)
        assertEquals(3, fallbackUpdated.getInt("group_id"))
    }

    @Test fun groupTypeCacheSharesConcurrentRequestsAndExpires() = runTest {
        var requests = 0
        var clock = 0L
        val repository = NrlManagementRepository({ operation, _ ->
            assertEquals(NrlOperation.GROUP_GET, operation)
            requests++
            ApiResponse(20000, JSONObject("{\"data\":{\"id\":7,\"type\":10}}"))
        }, now = { clock })
        val values = List(5) { async { repository.groupType(7) } }.awaitAll()
        assertEquals(List(5) { 10 }, values)
        assertEquals(1, requests)
        assertEquals(10, repository.groupType(7))
        assertEquals(1, requests)
        clock = 61_000
        assertEquals(10, repository.groupType(7))
        assertEquals(2, requests)
    }

    @Test fun typedListConsumersUseTheirOperationAndModels() = runTest {
        var operation: NrlOperation? = null
        val repository = NrlManagementRepository({ selected, _ ->
            operation = selected
            ApiResponse(20000, JSONObject("{\"data\":{\"items\":[{\"id\":1,\"callsign\":\"N0CALL\",\"name\":\"Node\"}]}}"))
        })
        assertEquals(1, repository.users().single().id)
        assertEquals(NrlOperation.USER_LIST, operation)
        assertEquals(1, repository.registrations().single().id)
        assertEquals(NrlOperation.REG_LIST, operation)
        assertEquals(1, repository.nodes().single().id)
        assertEquals(NrlOperation.SERVER_LIST, operation)
    }

    @Test fun deviceMutationHandlesSingleDeviceItemsWithNestedObjectsAndNormalizesPayload() = runTest {
        val calls = mutableListOf<NrlOperation>()
        var sentPayload: JSONObject? = null
        val repository = NrlManagementRepository({ operation, body ->
            calls += operation
            when (operation) {
                NrlOperation.DEVICE_QUERY -> ApiResponse(
                    20000,
                    JSONObject(
                        """
                        {
                          "code": 20000,
                          "data": {
                            "items": {
                              "id": 42,
                              "callsign": "BG4TEST",
                              "ssid": 115,
                              "group_id": 0,
                              "dmrid": "",
                              "chan_name": {"0": "A", "1": "B"},
                              "device_parm": {"tx": 1}
                            }
                          }
                        }
                        """.trimIndent(),
                    ),
                )
                NrlOperation.DEVICE_UPDATE -> {
                    sentPayload = body
                    ApiResponse(20000, JSONObject("{\"code\":20000}"))
                }
                else -> error("Unexpected operation: $operation")
            }
        })

        repository.mutateDevice(JSONObject().put("callsign", "BG4TEST").put("ssid", 115)) {
            it.put("group_id", 2)
        }

        assertEquals(listOf(NrlOperation.DEVICE_QUERY, NrlOperation.DEVICE_UPDATE), calls)
        assertEquals(42, sentPayload?.getInt("id"))
        assertEquals("BG4TEST", sentPayload?.getString("callsign"))
        assertEquals(2, sentPayload?.getInt("group_id"))
        assertEquals(0, sentPayload?.getInt("dmrid"))
        assertEquals("A", sentPayload?.getJSONArray("chan_name")?.getString(0))
        assertEquals("B", sentPayload?.getJSONArray("chan_name")?.getString(1))
    }
}
