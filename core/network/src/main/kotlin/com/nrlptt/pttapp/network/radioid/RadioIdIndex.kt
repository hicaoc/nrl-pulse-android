package com.nrlptt.pttapp.network.radioid

data class RadioIdRecord(
    val id: Int,
    val callsign: String,
    val name: String,
    val city: String,
    val state: String,
    val country: String,
)

data class DmrResolvedIdentity(
    val callsign: String,
    val name: String,
    val location: String,
)

object DmrIdentityResolver {
    fun resolve(serverCallsign: String, record: RadioIdRecord?): DmrResolvedIdentity {
        val server = serverCallsign.trim()
        val location = listOfNotNull(record?.city, record?.state, record?.country)
            .map(String::trim).filter(String::isNotEmpty).joinToString(", ")
        return DmrResolvedIdentity(
            callsign = server.ifEmpty { record?.callsign.orEmpty() },
            name = record?.name.orEmpty(),
            location = location,
        )
    }
}

class RadioIdIndex {
    @Volatile private var records = emptyMap<Int, RadioIdRecord>()
    fun record(id: Int): RadioIdRecord? = records[id]
    fun all(): Map<Int, RadioIdRecord> = records
    fun replace(newRecords: Map<Int, RadioIdRecord>) { records = newRecords.toMap() }
}
