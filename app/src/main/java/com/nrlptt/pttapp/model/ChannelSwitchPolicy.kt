package com.nrlptt.pttapp.model

import com.nrlptt.pttapp.RoomListReducer

sealed interface ChannelSwitchTarget {
    data class NrlGroupTarget(val group: PttGroup) : ChannelSwitchTarget
    data class DmrTalkgroupTarget(val slot: Int, val talkgroup: DmrTalkgroup) : ChannelSwitchTarget
    data class FmoServerTarget(val server: FmoServer) : ChannelSwitchTarget
}

/**
 * Pure policy for stepping channels via hardware rotary knobs (e.g. Hytera PDC680 / PDC690
 * volume-press + rotate channel knob) while broadband PoC is connected:
 * - NRL: cycles rooms in the current UI list order (`groupSortMode`).
 * - DMR: cycles talkgroups on the active timeslot (`dmr.talkgroupChoices`).
 * - FMO: cycles certificate-verified connectable servers (`probe.kind == "connectable"`).
 */
object ChannelSwitchPolicy {
    fun isBroadbandEligible(state: AppUiState): Boolean {
        if (state.isTransmitting) return false
        return when (state.selectedNetwork) {
            NetworkMode.NRL, NetworkMode.DMR -> state.connectionStatus == ConnectionStatus.CONNECTED
            NetworkMode.FMO ->
                state.connectionStatus == ConnectionStatus.CONNECTED ||
                    state.connectionStatus == ConnectionStatus.CONNECTING
        }
    }

    fun nrlCandidates(state: AppUiState): List<PttGroup> = RoomListReducer.filter(
        groups = state.groups,
        activeRoomIds = state.activeRoomIds,
        showAll = true,
        query = "",
        sortMode = state.groupSortMode,
    )

    fun dmrCandidates(state: AppUiState): List<DmrTalkgroup> = state.dmr.talkgroupChoices

    fun fmoConnectableCandidates(state: AppUiState): List<FmoServer> = state.fmoServers
        .filter { server ->
            FmoAutoConnectPolicy.isConnectableCandidate(server, state.fmoServerProbeStates) &&
                state.fmoServerProbeStates[server.id]?.kind == "connectable"
        }
        .sortedWith(
            compareByDescending<FmoServer> { it.favorite }
                .thenByDescending { it.online }
                .thenBy { it.name }
                .thenBy { it.id },
        )

    fun nextTarget(state: AppUiState, delta: Int): ChannelSwitchTarget? {
        if (delta == 0 || !isBroadbandEligible(state)) return null
        return when (state.selectedNetwork) {
            NetworkMode.NRL -> {
                val rooms = nrlCandidates(state)
                val currentId = state.currentGroup?.id
                val target = stepInList(
                    items = rooms,
                    currentIndex = rooms.indexOfFirst { it.id == currentId },
                    delta = delta,
                ) ?: return null
                if (target.id == currentId) null else ChannelSwitchTarget.NrlGroupTarget(target)
            }
            NetworkMode.DMR -> {
                val choices = dmrCandidates(state)
                val currentTg = state.dmr.currentTalkgroup
                val target = stepInList(
                    items = choices,
                    currentIndex = choices.indexOfFirst { it.id == currentTg },
                    delta = delta,
                ) ?: return null
                if (target.id == currentTg) null else ChannelSwitchTarget.DmrTalkgroupTarget(state.dmr.slot, target)
            }
            NetworkMode.FMO -> {
                val servers = fmoConnectableCandidates(state)
                val currentId = state.fmoServer.id
                val target = stepInList(
                    items = servers,
                    currentIndex = servers.indexOfFirst { it.id == currentId },
                    delta = delta,
                ) ?: return null
                if (target.id == currentId) null else ChannelSwitchTarget.FmoServerTarget(target)
            }
        }
    }

    private fun <T> stepInList(items: List<T>, currentIndex: Int, delta: Int): T? {
        if (items.isEmpty()) return null
        if (currentIndex >= 0 && items.size < 2) return null
        val nextIndex = if (currentIndex < 0) {
            if (delta > 0) 0 else items.lastIndex
        } else {
            Math.floorMod(currentIndex + delta, items.size)
        }
        return items[nextIndex]
    }
}
