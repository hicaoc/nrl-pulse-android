package com.nrlptt.pttapp.companion

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import com.nrlptt.pttapp.model.CompanionSnapshot
import com.nrlptt.pttapp.model.WearProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

class WearBridge(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableReachable = MutableStateFlow(false)
    val reachable = mutableReachable.asStateFlow()
    fun publish(snapshot: CompanionSnapshot) {
        scope.launch {
            val nodes = runCatching { Tasks.await(Wearable.getNodeClient(appContext).connectedNodes) }.getOrDefault(emptyList())
            mutableReachable.value = nodes.isNotEmpty()
            val data = JSONObject().put("title", snapshot.title).put("subtitle", snapshot.subtitle)
                .put("connected", snapshot.connection.name).put("tx", snapshot.isTransmitting).put("rx", snapshot.isReceiving)
                .put("generation", snapshot.generation).toString().toByteArray()
            nodes.forEach { node -> runCatching { Tasks.await(Wearable.getMessageClient(appContext).sendMessage(node.id, WearProtocol.SNAPSHOT, data)) } }
        }
    }
    override fun close() { scope.cancel() }
    fun sendStop() {
        scope.launch {
            val nodes = runCatching { Tasks.await(Wearable.getNodeClient(appContext).connectedNodes) }.getOrDefault(emptyList())
            nodes.forEach { node -> runCatching { Tasks.await(Wearable.getMessageClient(appContext).sendMessage(node.id, WearProtocol.STOP, ByteArray(0))) } }
        }
    }
}
