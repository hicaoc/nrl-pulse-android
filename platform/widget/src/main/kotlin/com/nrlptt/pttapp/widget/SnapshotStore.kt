package com.nrlptt.pttapp.widget

import android.content.Context
import com.nrlptt.pttapp.model.CompanionAction
import com.nrlptt.pttapp.model.CompanionConnection
import com.nrlptt.pttapp.model.CompanionNetwork
import com.nrlptt.pttapp.model.CompanionSnapshot
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONObject

class SnapshotStore(context: Context) {
    private val file = File(context.filesDir, "companion/snapshot.json")
    @Synchronized fun save(snapshot: CompanionSnapshot) {
        val json = JSONObject().put("network", snapshot.network.name).put("destination", snapshot.destination)
            .put("speaker", snapshot.speaker).put("connection", snapshot.connection.name).put("tx", snapshot.isTransmitting)
            .put("rx", snapshot.isReceiving).put("generation", snapshot.generation).put("updatedAt", snapshot.updatedAt)
            .put("actionToken", snapshot.actionToken).put("actionExpiresAt", snapshot.actionExpiresAt)
            .put("callsign", snapshot.callsign).put("groupLabel", snapshot.groupLabel)
            .put("channelCode", snapshot.channelCode).put("channelName", snapshot.channelName).toString()
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, ".snapshot.tmp")
        temporary.writeText(json)
        if (!temporary.renameTo(file)) { file.writeText(json); temporary.delete() }
    }
    @Synchronized fun load(): CompanionSnapshot = runCatching {
        val json = JSONObject(file.readText())
        CompanionSnapshot(
            CompanionNetwork.valueOf(json.getString("network")), json.optString("destination"), json.optString("speaker"),
            CompanionConnection.valueOf(json.getString("connection")), json.optBoolean("tx"), json.optBoolean("rx"),
            json.optLong("generation"), json.optLong("updatedAt"), json.optString("actionToken"), json.optLong("actionExpiresAt"),
            json.optString("callsign"), json.optString("groupLabel"),
            json.optString("channelCode"), json.optString("channelName"),
        )
    }.getOrDefault(CompanionSnapshot())
}

object CompanionActionBus {
    val actions = MutableSharedFlow<CompanionAction>(extraBufferCapacity = 8)
    val subscriptionCount = actions.subscriptionCount
}
