package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.network.aprs.AprsRecord
import com.nrlptt.pttapp.network.mqtt.MqttClient
import com.nrlptt.pttapp.network.mqtt.MqttConfiguration
import com.nrlptt.pttapp.network.mqtt.MqttConnectionState
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FmoDiscoveredServer(
    val host: String,
    val port: Int = 1883,
    val callsign: String,
    val name: String = "",
    val uid: ULong? = null,
    val fingerprint: ByteArray? = null,
    val online: Int = 0,
    val total: Int = 0,
    val lastSeen: Long = 0,
    val favorite: Boolean = false,
) {
    val id get() = "${host.lowercase()}:$port"
    companion object { fun from(record: AprsRecord) = FmoDiscoveredServer(record.host.orEmpty(), record.port ?: 1883,
        record.callsign, record.name.orEmpty(), record.uid, record.certificate?.fingerprint, record.online ?: 0, record.total ?: 0, record.lastSeen) }
}

sealed interface FmoProbeState {
    data object Unknown : FmoProbeState
    data object Probing : FmoProbeState
    data object Connectable : FmoProbeState
    data class Untrusted(val reason: String) : FmoProbeState
    data class Unavailable(val reason: String) : FmoProbeState
}

class FmoServerDirectory(
    private val retentionMs: Long = DEFAULT_RETENTION_MS,
    private val maximumCount: Int = 1000,
) {
    private val servers = mutableMapOf<String, FmoDiscoveredServer>()

    @Synchronized fun load(initial: List<FmoDiscoveredServer>, nowMs: Long = System.currentTimeMillis()): List<FmoDiscoveredServer> {
        initial.forEach { server ->
            if (server.host.isNotBlank()) servers[server.id] = server
        }
        pruneInternal(nowMs)
        return snapshot()
    }

    @Synchronized fun reconcile(records: List<AprsRecord>, nowMs: Long = System.currentTimeMillis()): List<FmoDiscoveredServer> {
        records.forEach { record ->
            val incoming = FmoDiscoveredServer.from(record)
            if (incoming.host.isNotBlank()) {
                val existing = servers[incoming.id]
                servers[incoming.id] = incoming.copy(
                    name = incoming.name.ifBlank { existing?.name.orEmpty() },
                    uid = incoming.uid ?: existing?.uid,
                    fingerprint = incoming.fingerprint?.takeIf { it.isNotEmpty() } ?: existing?.fingerprint,
                    favorite = existing?.favorite == true,
                )
            }
        }
        pruneInternal(nowMs)
        return snapshot()
    }

    @Synchronized fun pruneExpired(nowMs: Long = System.currentTimeMillis()): Boolean = pruneInternal(nowMs)

    private fun pruneInternal(nowMs: Long): Boolean {
        var changed = false
        val iterator = servers.entries.iterator()
        while (iterator.hasNext()) {
            val server = iterator.next().value
            if (!server.favorite && server.lastSeen > 0 && nowMs - server.lastSeen > retentionMs) {
                iterator.remove()
                changed = true
            }
        }
        while (servers.size > maximumCount) {
            val victim = servers.values.filterNot { it.favorite }.minByOrNull { it.lastSeen } ?: break
            servers.remove(victim.id)
            changed = true
        }
        return changed
    }

    @Synchronized fun toggleFavorite(id: String) {
        servers[id]?.let { servers[id] = it.copy(favorite = !it.favorite) }
    }
    @Synchronized fun delete(id: String) { servers.remove(id) }
    @Synchronized fun snapshot() = servers.values.sortedWith(compareByDescending<FmoDiscoveredServer> { it.favorite }.thenByDescending { it.online }.thenBy { it.name.ifEmpty { it.callsign } })

    companion object {
        const val DEFAULT_RETENTION_MS: Long = 7L * 24 * 60 * 60 * 1000
    }
}

class FmoServerProbeCoordinator(
    private val identityProvider: () -> FmoIdentity,
    private val certificateFingerprintProvider: () -> ByteArray = { ByteArray(0) },
    private val configurationFactory: (FmoDiscoveredServer, FmoIdentity) -> MqttConfiguration,
    private val clientFactory: () -> MqttClient = { MqttClient(clientSuffix = "PROBE") },
    private val timeoutMs: Long = 15000,
    private val maximumConcurrent: Int = 3,
    private val retryDelaysMs: List<Long> = listOf(30000, 60000, 300000, 900000),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    private data class Key(val identity: String, val uid: ULong, val cert: String, val server: String, val serverUid: ULong, val fingerprint: String)
    private data class Request(val server: FmoDiscoveredServer, val identity: FmoIdentity, val key: Key)
    private class Active(val request: Request, val client: MqttClient, val jobs: List<Job>)
    private val lock = Any()
    private val completed = mutableMapOf<Key, FmoProbeState>()
    private val active = mutableMapOf<Key, Active>()
    private var queue = emptyList<Request>()
    private var latestServers = emptyList<FmoDiscoveredServer>()
    private var activeIdentity: FmoIdentity? = null
    private var activeCertificate = ""
    private val retryAttempts = mutableMapOf<Key, Int>()
    private val mutableStates = MutableStateFlow<Map<String, FmoProbeState>>(emptyMap())
    val states = mutableStates.asStateFlow()

    fun reconcile(servers: List<FmoDiscoveredServer>) {
        val current = servers.distinctBy(FmoDiscoveredServer::id)
        val identity: FmoIdentity
        val certificate: ByteArray
        try {
            identity = identityProvider()
            certificate = certificateFingerprintProvider()
        } catch (_: Throwable) {
            val toStop = synchronized(lock) {
                latestServers = current
                queue = emptyList()
                val old = active.values.toList()
                active.clear()
                old
            }
            toStop.forEach(::stop)
            mutableStates.value = current.associate { it.id to FmoProbeState.Unknown }
            return
        }
        val certificateKey = certificate.contentToString()
        val (toStop, snapshotStates) = synchronized(lock) {
            latestServers = current
            if (activeIdentity != identity || activeCertificate != certificateKey) {
                completed.clear()
                retryAttempts.clear()
                activeIdentity = identity
                activeCertificate = certificateKey
            }
            val requests = current.mapNotNull { server ->
                if (server.host.isBlank() || server.uid == null || server.fingerprint?.isNotEmpty() != true) null
                else Request(server, identity, Key(identity.callsign, identity.uid, certificateKey, server.id, server.uid, server.fingerprint.contentToString()))
            }
            val desired = requests.map(Request::key).toSet()
            val removed = active.filterKeys { it !in desired }.values.toList()
            active.keys.retainAll(desired)
            queue = requests.filter { completed[it.key] == null && active[it.key] == null }
            val statesMap = current.associate { server ->
                val request = requests.firstOrNull { it.server.id == server.id }
                server.id to when {
                    request == null -> FmoProbeState.Unknown
                    active[request.key] != null -> FmoProbeState.Probing
                    else -> completed[request.key] ?: FmoProbeState.Unknown
                }
            }
            removed to statesMap
        }
        toStop.forEach(::stop)
        mutableStates.value = snapshotStates
        startNext()
    }

    private fun startNext() {
        while (true) {
            val request = synchronized(lock) {
                if (active.size >= maximumConcurrent || queue.isEmpty()) return
                var next: Request? = null
                while (queue.isNotEmpty() && next == null) {
                    val candidate = queue.first()
                    queue = queue.drop(1)
                    if (completed[candidate.key] == null && active[candidate.key] == null) {
                        next = candidate
                    }
                }
                next
            } ?: return
            startProbe(request)
        }
    }

    private fun startProbe(request: Request) {
        val client = clientFactory()
        val collector = scope.launch {
            client.state.collect { status ->
                when (status) {
                    MqttConnectionState.Connected -> finish(request, FmoProbeState.Connectable)
                    is MqttConnectionState.Failed -> finish(request,
                        if ("CONNACK" in status.reason) FmoProbeState.Untrusted(status.reason) else FmoProbeState.Unavailable(status.reason))
                    else -> Unit
                }
            }
        }
        val timeout = scope.launch { delay(timeoutMs); finish(request, FmoProbeState.Unavailable("MQTT 验证超时")) }
        val installed = synchronized(lock) {
            if (completed[request.key] != null || active[request.key] != null) false
            else {
                active[request.key] = Active(request, client, listOf(collector, timeout))
                true
            }
        }
        if (!installed) {
            collector.cancel()
            timeout.cancel()
            client.close()
            return
        }
        mutableStates.value = mutableStates.value + (request.server.id to FmoProbeState.Probing)
        runCatching { client.connect(configurationFactory(request.server, request.identity)) }
            .onFailure { finish(request, FmoProbeState.Untrusted(it.message ?: "配置无效")) }
    }

    private fun finish(request: Request, result: FmoProbeState) {
        val (probe, shouldScheduleRetry) = synchronized(lock) {
            val existing = active.remove(request.key) ?: return
            completed[request.key] = result
            if (result == FmoProbeState.Connectable) retryAttempts.remove(request.key)
            existing to (result is FmoProbeState.Unavailable)
        }
        stop(probe)
        if (shouldScheduleRetry) scheduleRetry(request)
        mutableStates.value = mutableStates.value + (request.server.id to result)
        startNext()
    }

    private fun scheduleRetry(request: Request) {
        val delayMs = synchronized(lock) {
            val attempt = (retryAttempts[request.key] ?: 0) + 1
            retryAttempts[request.key] = attempt
            retryDelaysMs[(attempt - 1).coerceAtMost(retryDelaysMs.lastIndex)]
        }
        scope.launch {
            delay(delayMs)
            val serversToReconcile = synchronized(lock) {
                if (completed[request.key] is FmoProbeState.Unavailable) {
                    completed.remove(request.key)
                    latestServers.toList()
                } else null
            }
            if (serversToReconcile != null) reconcile(serversToReconcile)
        }
    }

    fun retry(server: FmoDiscoveredServer) {
        val (toStop, serversToReconcile) = synchronized(lock) {
            completed.keys.removeIf { it.server == server.id }
            val removed = active.filterKeys { it.server == server.id }.values.toList()
            active.keys.removeIf { it.server == server.id }
            removed to latestServers.toList()
        }
        toStop.forEach(::stop)
        reconcile(serversToReconcile)
    }

    fun markConnectable(server: FmoDiscoveredServer) {
        val toStop = synchronized(lock) {
            val removed = active.filterKeys { it.server == server.id }.values.toList()
            active.keys.removeIf { it.server == server.id }
            val matchingKeys = completed.keys.filter { it.server == server.id }
            matchingKeys.forEach { completed[it] = FmoProbeState.Connectable }
            if (matchingKeys.isEmpty()) {
                try {
                    val identity = identityProvider()
                    activeIdentity = identity
                    activeCertificate = certificateFingerprintProvider().contentToString()
                    server.uid?.let { uid ->
                        completed[Key(identity.callsign, identity.uid, activeCertificate, server.id, uid, server.fingerprint?.contentToString().orEmpty())] = FmoProbeState.Connectable
                    }
                } catch (_: Throwable) { }
            }
            removed
        }
        toStop.forEach(::stop)
        mutableStates.value = mutableStates.value + (server.id to FmoProbeState.Connectable)
        startNext()
    }

    private fun stop(probe: Active) {
        probe.jobs.forEach(Job::cancel)
        probe.client.close()
    }

    private fun cancelAll() {
        val toStop = synchronized(lock) {
            val old = active.values.toList()
            active.clear()
            old
        }
        toStop.forEach(::stop)
    }

    fun availableServers(): List<FmoDiscoveredServer> = synchronized(lock) { latestServers.toList() }
        .filter { states.value[it.id] == FmoProbeState.Connectable }
        .sortedWith(compareByDescending<FmoDiscoveredServer> { it.online }.thenBy { it.name.ifEmpty { it.callsign } })

    override fun close() { cancelAll(); scope.cancel() }
}
