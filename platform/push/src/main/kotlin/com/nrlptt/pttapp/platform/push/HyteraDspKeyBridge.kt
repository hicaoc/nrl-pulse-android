package com.nrlptt.pttapp.platform.push

import android.content.Context
import android.os.Looper
import android.util.Log
import java.lang.reflect.Method

/**
 * Direct runtime bridge to Hytera PDC680 / PDC690's `dsp_service` (`android.dsp.proxy.DspManager`
 * -> `CommonManager.registerCommonManagerListener(CommonManagerListener)`).
 *
 * Unlike `com.dream.thirdpartyDefine` broadcasts (which only fire for keys explicitly set to
 * "第三方自定义" in system settings and never fire for front P1/P2 keys `2`/`3` or volume/blue-ring
 * keys `22`/`23`), `CommonManagerListener.unsolKeyStatus(key, operation)` receives ALL physical
 * hardware keys on PDC680 / PDC690 directly from the radio DSP — including in background and with
 * the screen off.
 */
internal class HyteraDspKeyBridge(
    private val appContext: Context,
    private val onKeyEvent: (rawKey: Int, rawOperation: Int) -> Unit,
) {
    @Volatile private var commonManager: Any? = null
    @Volatile private var registeredListener: Any? = null

    val isConnected: Boolean
        get() = commonManager != null && registeredListener != null

    fun start(): Boolean {
        if (isConnected) return true
        if (!hasDspProxyClasses()) {
            BluetoothPttDiagLog.record("PDC", "dspKeyBridge unavailable (no android.dsp.proxy)")
            return false
        }
        return runCatching {
            val dspManager = appContext.getSystemService("dsp_service")
            if (dspManager == null) {
                BluetoothPttDiagLog.record("PDC", "dspKeyBridge: dsp_service is null")
                return false
            }
            val getCommon = dspManager.javaClass.getMethod("getCommonManager")
            val cm = getCommon.invoke(dspManager)
            if (cm == null) {
                BluetoothPttDiagLog.record("PDC", "dspKeyBridge: getCommonManager() returned null")
                return false
            }
            val listenerClass = Class.forName(LISTENER_CLASS_NAME)
            val ctor = listenerClass.getDeclaredConstructor(Function2::class.java)
            ctor.isAccessible = true
            val listener = ctor.newInstance(onKeyEvent)
            val registered = invokeRegister(cm, listener)
            if (!registered) {
                BluetoothPttDiagLog.record("PDC", "dspKeyBridge: registerCommonManagerListener method not found")
                return false
            }
            commonManager = cm
            registeredListener = listener
            Log.i(TAG, "Registered Hytera dsp_service CommonManagerListener")
            BluetoothPttDiagLog.record("PDC", "dspKeyBridge: registered OK")
            true
        }.onFailure { err ->
            Log.w(TAG, "Failed to register Hytera dsp_service key listener: ${err.message}")
            BluetoothPttDiagLog.record("PDC", "dspKeyBridge failed: ${err.javaClass.simpleName}: ${err.message}")
            commonManager = null
            registeredListener = null
        }.getOrDefault(false)
    }

    fun stop() {
        val cm = commonManager
        val listener = registeredListener
        commonManager = null
        registeredListener = null
        if (cm == null || listener == null) return
        runCatching {
            val method = cm.javaClass.methods.firstOrNull { m ->
                m.name == "unregisterCommonManagerListener" &&
                    m.parameterTypes.size == 1 &&
                    m.parameterTypes[0].isInstance(listener)
            }
            method?.invoke(cm, listener)
        }.onFailure { err ->
            Log.w(TAG, "unregisterCommonManagerListener failed: ${err.message}")
        }
    }

    private fun invokeRegister(cm: Any, listener: Any): Boolean {
        val methods: Array<Method> = cm.javaClass.methods
        val withLooper = methods.firstOrNull { m ->
            m.name == "registerCommonManagerListener" &&
                m.parameterTypes.size == 2 &&
                m.parameterTypes[0].isInstance(listener) &&
                m.parameterTypes[1] == Looper::class.java
        }
        if (withLooper != null) {
            withLooper.invoke(cm, listener, Looper.getMainLooper())
            return true
        }
        val singleArg = methods.firstOrNull { m ->
            m.name == "registerCommonManagerListener" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0].isInstance(listener)
        }
        if (singleArg != null) {
            singleArg.invoke(cm, listener)
            return true
        }
        return false
    }

    companion object {
        private const val TAG = "HyteraDspKeyBridge"
        private const val LISTENER_CLASS_NAME = "com.nrlptt.pttapp.platform.push.HyteraDspCommonKeyListener"

        fun hasDspProxyClasses(): Boolean = runCatching {
            Class.forName("android.dsp.proxy.DspManager")
            Class.forName("android.dsp.proxy.CommonManager")
            Class.forName("android.dsp.proxy.CommonManagerListener")
            true
        }.getOrDefault(false)
    }
}
