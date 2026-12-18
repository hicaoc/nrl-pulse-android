package com.nrlptt.pttapp.audio

internal object MicrophoneErrorFormatter {
    fun format(
        networkLabel: String? = null,
        error: Throwable? = null,
        hasRecordPermission: Boolean = true,
    ): String {
        val prefix = if (networkLabel.isNullOrBlank()) "无法启动麦克风：" else "无法启动 $networkLabel 麦克风："
        val raw = error?.message.orEmpty()
        val detail = when {
            !hasRecordPermission ||
                error is SecurityException ||
                raw.contains("RECORD_AUDIO", ignoreCase = true) ||
                raw.contains("permission", ignoreCase = true) ->
                "未授予录音权限，请在系统设置中开启录音权限（熄屏或后台按 PTT 需开启后台/始终允许录音权限）"
            raw.contains("uninitialized AudioRecord", ignoreCase = true) ||
                raw.contains("AudioRecord could not be initialized", ignoreCase = true) ||
                raw.contains("startRecording", ignoreCase = true) ->
                "录音设备初始化失败。即使已开启麦克风权限，部分机型仍需在系统应用权限中开启额外的录音权限（如“始终允许录音”或“后台/熄屏录音”），并确认麦克风未被其他应用占用"
            raw.contains("Unsupported capture rate", ignoreCase = true) ->
                "当前音频设备不支持该录音采样率，请切换音频设备后重试"
            raw.contains("音频焦点") ->
                "当前音频通道被其他应用或通话占用，请稍后重试"
            raw.any { it.code in 0x4E00..0x9FFF } ->
                raw
            else ->
                "录音启动失败，请检查录音权限（熄屏按 PTT 需打开后台/始终录音权限）及音频设备状态"
        }
        return "$prefix$detail"
    }

    fun isMicrophonePermissionRelated(message: String): Boolean =
        message.contains("录音权限") || message.contains("麦克风权限")
}
