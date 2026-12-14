package com.nrlptt.pttapp.data

import com.nrlptt.pttapp.database.NrlDatabase
import com.nrlptt.pttapp.database.ServerEntity
import com.nrlptt.pttapp.model.ServerProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class CustomServerStore(private val database: NrlDatabase) {
    fun load(): List<ServerProfile> = runBlocking(Dispatchers.IO) {
        database.servers().observeCustom().first().map {
            ServerProfile(it.id, it.name, it.apiUrl, it.udpHost, it.udpPort, it.online, it.total, isCustom = true)
        }
    }

    fun save(server: ServerProfile) {
        require(server.isCustom)
        runBlocking(Dispatchers.IO) {
            database.servers().upsert(ServerEntity(
                server.id, server.name, server.apiUrl, server.udpHost, server.udpPort,
                server.online, server.total, isCustom = true,
            ))
        }
    }

    fun delete(id: String) {
        runBlocking(Dispatchers.IO) { database.servers().deleteCustom(id) }
    }
}
