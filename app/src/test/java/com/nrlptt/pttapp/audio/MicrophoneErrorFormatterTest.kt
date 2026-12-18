package com.nrlptt.pttapp.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneErrorFormatterTest {
    @Test
    fun translatesUninitializedAudioRecordToActionableChinese() {
        val message = MicrophoneErrorFormatter.format(
            networkLabel = "DMR",
            error = IllegalStateException("startRecording() called on an uninitialized AudioRecord."),
            hasRecordPermission = true,
        )
        assertTrue(message.startsWith("无法启动 DMR 麦克风："))
        assertTrue(message.contains("录音设备初始化失败"))
        assertTrue(message.contains("熄屏"))
        assertFalse(message.contains("startRecording"))
        assertFalse(message.contains("AudioRecord"))
        assertTrue(MicrophoneErrorFormatter.isMicrophonePermissionRelated(message))
    }

    @Test
    fun translatesMissingPermissionToChineseGuidance() {
        val message = MicrophoneErrorFormatter.format(
            networkLabel = "DMR",
            error = SecurityException("RECORD_AUDIO permission is required"),
            hasRecordPermission = false,
        )
        assertTrue(message.contains("未授予录音权限"))
        assertTrue(message.contains("系统设置"))
        assertFalse(message.contains("RECORD_AUDIO"))
        assertTrue(MicrophoneErrorFormatter.isMicrophonePermissionRelated(message))
    }

    @Test
    fun preservesChineseErrorMessagesSuchAsAudioFocus() {
        val message = MicrophoneErrorFormatter.format(
            networkLabel = null,
            error = IllegalStateException("无法获取音频焦点"),
            hasRecordPermission = true,
        )
        assertTrue(message.startsWith("无法启动麦克风："))
        assertTrue(message.contains("音频通道被其他应用或通话占用"))
    }
}
