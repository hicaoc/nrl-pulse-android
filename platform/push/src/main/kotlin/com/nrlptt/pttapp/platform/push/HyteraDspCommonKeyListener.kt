package com.nrlptt.pttapp.platform.push

import android.dsp.proxy.CommonManagerListener

/**
 * Isolated subclass of Hytera PDC680 / PDC690's bootclasspath class
 * `android.dsp.proxy.CommonManagerListener`.
 *
 * Loaded reflectively by [HyteraDspKeyBridge] ONLY when `android.dsp.proxy.*` classes are
 * confirmed present on the device, so ordinary Android phones never load or verify this class.
 */
internal class HyteraDspCommonKeyListener(
    private val callback: (Int, Int) -> Unit,
) : CommonManagerListener() {
    override fun unsolKeyStatus(key: Int, operation: Int) {
        callback(key, operation)
    }
}
