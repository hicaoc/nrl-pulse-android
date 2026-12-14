package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.CallRecord
import java.util.Date

object NrlReportContract {
    const val SUPPORT_EMAIL = "cnlghui@outlook.com"

    fun subject(record: CallRecord): String = "PTTApp report: ${record.callsign}-${record.ssid}"

    fun content(state: AppUiState, record: CallRecord, reason: String, details: String): String = buildString {
        appendLine("Reported user: ${record.callsign}-${record.ssid}")
        appendLine("Reason: $reason")
        appendLine("Server: ${state.selectedServer.udpHost}")
        appendLine("Group: ${state.currentGroup?.name ?: ""} (${state.currentGroup?.id ?: record.groupId})")
        appendLine("Record: ${record.id}")
        appendLine("Record time: ${Date(record.startedAt)}")
        appendLine("Network: ${record.network}")
        appendLine("Codec: ${record.codec}")
        if (record.dmrId.isNotBlank()) appendLine("DMR ID: ${record.dmrId}")
        if (details.isNotBlank()) appendLine("Additional details: ${details.trim()}")
    }
}
