package com.nrlptt.pttapp.model

enum class PttEffectType(val rawValue: String) {
    RIPPLE("ripple"), DOT_MATRIX("dotMatrix"), SPECTRUM("spectrum"), PARTICLE("particle"), GLOW_PULSE("glowPulse");
    companion object { fun fromRaw(value: String?) = entries.firstOrNull { it.rawValue == value } ?: RIPPLE }
}

enum class SpectrumStyle(val rawValue: String) {
    CLASSIC("classic"), STANDARD("standard"), TEXT_TOP("textTop"), SYMMETRIC("symmetric"), WIDE_BAR("wideBar"), COMPACT("compact");
    companion object { fun fromRaw(value: String?) = entries.firstOrNull { it.rawValue == value } ?: SYMMETRIC }
}

enum class PttVisualState { IDLE, RX, TX, FULL_DUPLEX }
fun pttVisualState(isTransmitting: Boolean, isReceiving: Boolean) = when {
    isTransmitting && isReceiving -> PttVisualState.FULL_DUPLEX
    isTransmitting -> PttVisualState.TX
    isReceiving -> PttVisualState.RX
    else -> PttVisualState.IDLE
}
fun visualPhase(nowMs: Long, cycleMs: Long = 1500, reducedMotion: Boolean): Float =
    if (reducedMotion) 0f else ((nowMs % cycleMs).toFloat() / cycleMs).coerceIn(0f, 1f)
