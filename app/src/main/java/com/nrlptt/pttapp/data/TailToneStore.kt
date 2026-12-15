package com.nrlptt.pttapp.data

import android.content.Context
import com.nrlptt.pttapp.model.TailToneClip
import com.nrlptt.pttapp.model.TailToneKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class TailToneStore(context: Context) {
    private val directory = File(context.filesDir, "tail-tones").apply { mkdirs() }
    private val metadata = File(directory, "clips.json")

    fun load(): List<TailToneClip> {
        val defaults = TailToneClip.builtins()
        if (!metadata.exists()) return defaults
        return runCatching {
            val text = metadata.readText()
            val loaded = if (text.trimStart().startsWith("[")) defaults + parse(JSONArray(text))
            else {
                val root = JSONObject(text)
                if (root.optInt("version") == 2) parse(root.getJSONArray("clips")) else defaults + parse(root.getJSONArray("clips"))
            }
            loaded.distinctBy { it.id }.ifEmpty { defaults }
        }.getOrDefault(defaults)
    }

    fun save(clips: List<TailToneClip>) {
        runCatching {
            directory.mkdirs()
            val array = JSONArray()
            clips.distinctBy { it.id }.forEach { clip ->
                array.put(JSONObject().put("id", clip.id).put("name", clip.name).put("kind", clip.kind.name)
                    .put("value", clip.value).put("sampleCount", clip.sampleCount).put("wpm", clip.wordsPerMinute)
                    .put("frequency", clip.frequencyHz).put("file", clip.filePath ?: ""))
            }
            metadata.writeText(JSONObject().put("version", 2).put("clips", array).toString())
        }
    }

    fun savePcm(samples: ShortArray, name: String): TailToneClip {
        val id = "audio-${UUID.randomUUID()}"
        val file = File(directory, "$id.pcm")
        val bytes = java.nio.ByteBuffer.allocate(samples.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        samples.forEach(bytes::putShort)
        file.writeBytes(bytes.array())
        return TailToneClip(id, name.ifBlank { "导入尾音" }, TailToneKind.AUDIO, sampleCount = samples.size, filePath = file.absolutePath)
    }

    fun readPcm(clip: TailToneClip): ShortArray? {
        val bytes = runCatching { File(clip.filePath ?: return null).readBytes() }.getOrNull() ?: return null
        val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(buffer.remaining()).also(buffer::get)
    }

    fun deleteAudio(clip: TailToneClip?) {
        val path = clip?.filePath ?: return
        runCatching {
            val file = File(path)
            if (file.canonicalFile.parentFile == directory.canonicalFile) file.delete()
        }
    }

    private fun parse(array: JSONArray): List<TailToneClip> = buildList {
        for (index in 0 until array.length()) {
            runCatching {
                val item = array.getJSONObject(index)
                add(TailToneClip(
                    id = item.getString("id"), name = item.getString("name"), kind = TailToneKind.valueOf(item.getString("kind")),
                    value = item.optString("value"), sampleCount = item.optInt("sampleCount"), wordsPerMinute = item.optInt("wpm", 20).coerceIn(5, 30),
                    frequencyHz = item.optInt("frequency", 700).coerceIn(400, 1200), filePath = item.optString("file").ifBlank { null },
                ))
            }
        }
    }
}
