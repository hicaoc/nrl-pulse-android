package com.nrlptt.pttapp.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NrlApiParserTest {
    @Test
    fun parsesPlatformServerList() {
        val json = JSONObject("""{"code":20000,"data":{"items":[{"name":"NRL 主站","host":"m.nrlptt.com","port":"60050","online":201,"total":2187}]}}""")
        val servers = NrlApiParser.platformServers(json)

        assertEquals(1, servers.size)
        assertEquals("NRL 主站", servers[0].name)
        assertEquals("m.nrlptt.com", servers[0].udpHost)
        assertEquals(60050, servers[0].udpPort)
        assertEquals("https://m.nrlptt.com", servers[0].apiUrl)
    }

    @Test
    fun parsesBothArrayAndGroupedGroupResponses() {
        val array = JSONObject("""{"code":20000,"data":[{"id":10,"name":"CQ","type":0,"online":3}]}""")
        val grouped = JSONObject("""{"code":20000,"data":{"items":{"10":{"id":10,"name":"CQ","online":3}}}}""")

        assertEquals("CQ", NrlApiParser.groups(array).single().name)
        assertEquals(3, NrlApiParser.groups(grouped).single().onlineCount)
    }

    @Test
    fun parsesGroupDetailDeviceMap() {
        val json = JSONObject("""{"code":20000,"data":{"devmap":[{"callsign":"BG4HAM","ssid":68,"is_online":1,"dmrid":"4601001"}]}}""")

        val devices = NrlApiParser.devices(json)

        assertEquals("BG4HAM", devices.single().callsign)
        assertEquals(true, devices.single().isOnline)
    }

    @Test
    fun acceptsBothSuccessfulResponseCodes() {
        assertEquals("token", NrlApiParser.token(JSONObject("""{"code":60204,"data":{"token":"token"}}""")))
    }

    @Test
    fun rejectsWrongPasswordWithFriendlyError() {
        val err1 = runCatching {
            NrlApiParser.token(JSONObject("""{"code":60204,"message":"密码错误","data":null}"""))
        }.exceptionOrNull()
        assertEquals("密码错误", err1?.message)

        val err2 = runCatching {
            NrlApiParser.token(JSONObject("""{"code":60204,"data":{}}"""))
        }.exceptionOrNull()
        assertEquals("用户名或密码错误", err2?.message)
    }
}
