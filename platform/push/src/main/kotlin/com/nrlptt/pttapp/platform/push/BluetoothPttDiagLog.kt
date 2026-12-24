package com.nrlptt.pttapp.platform.push

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-memory timestamped ring buffer for diagnosing Bluetooth speaker-mic PTT, SCO audio routing,
 * AudioRecord/AudioTrack state, and Hytera PDC690 hardware bridge interactions on user devices.
 */
object BluetoothPttDiagLog {
    private const val MAX_LINES = 160
    private val lock = Any()
    private val buffer = ArrayDeque<String>(MAX_LINES)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun record(tag: String, message: String) {
        val clean = message.replace('\n', ' ').replace('\r', ' ').trim()
        if (clean.isEmpty()) return
        val snapshot = synchronized(lock) {
            val ts = timeFormat.format(Date())
            if (buffer.size >= MAX_LINES) buffer.removeFirst()
            buffer.addLast("$ts [$tag] $clean")
            buffer.toList()
        }
        _lines.value = snapshot
    }

    fun clear() {
        synchronized(lock) { buffer.clear() }
        _lines.value = emptyList()
    }

    fun exportText(header: String): String {
        val current = synchronized(lock) { buffer.toList() }
        return buildString {
            appendLine(header.trim())
            appendLine("--- 蓝牙 PTT 实时日志 (${current.size} 条) ---")
            if (current.isEmpty()) {
                appendLine("(暂无日志)")
            } else {
                current.forEach { appendLine(it) }
            }
        }
    }
}
