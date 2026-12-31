package com.nrlptt.pttapp.rig.driver

import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import kotlinx.coroutines.flow.StateFlow

interface RigProtocolDriver : AutoCloseable {
    val state: StateFlow<RigState>

    fun attach()
    fun detach()
    fun syncNow()
    fun setFrequency(hz: Long)
    fun setMode(mode: String, filterIndex: Int? = null)
    fun selectVfo(vfo: String)
    fun swapVfo()
    fun equalizeVfo()
    fun setSplit(on: Boolean)
    fun setToggle(kind: RigToggleKind, value: Int)
    fun setSlider(kind: RigSliderKind, percent: Int)
    fun setSoftPtt(on: Boolean)
    fun setRigPower(on: Boolean)
    fun setVoiceTransmitting(tx: Boolean)
    fun sendRaw(input: String)
    fun onIncomingBytes(bytes: ByteArray)
    fun clearSerialLog()
}
