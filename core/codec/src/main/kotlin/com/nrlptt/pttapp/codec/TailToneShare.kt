package com.nrlptt.pttapp.codec

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object TailToneShare {
    fun createIntent(context: Context, samples: ShortArray, fileName: String = "tail-tone.wav"): Intent {
        val directory = File(context.cacheDir, "tail-tones").apply { mkdirs() }
        val file = File(directory, fileName.ifBlank { "tail-tone.wav" })
        file.writeBytes(WavExporter.data(samples))
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND)
            .setType("audio/wav")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
