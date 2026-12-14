package com.nrlptt.pttapp.nrl

enum class PttGestureAction { START, STOP }

class PttGestureDetector(private val longPressMs: Long = 180) {
    private var startedAt = 0L
    private var active = false
    private var holding = false

    fun down(nowMs: Long) {
        startedAt = nowMs
        active = true
        holding = false
    }

    fun tick(nowMs: Long, moved: Boolean = false): PttGestureAction? {
        if (!active) return null
        if (moved) {
            active = false
            return if (holding) PttGestureAction.STOP else null
        }
        if (!holding && nowMs - startedAt >= longPressMs) {
            holding = true
            return PttGestureAction.START
        }
        return null
    }

    fun up(transmitting: Boolean, nowMs: Long): PttGestureAction? {
        if (!active) return null
        val wasHolding = holding || nowMs - startedAt >= longPressMs
        active = false
        return if (wasHolding || transmitting) PttGestureAction.STOP else PttGestureAction.START
    }

    fun cancel(): PttGestureAction? {
        if (!active) return null
        active = false
        return if (holding) PttGestureAction.STOP else null
    }
}
