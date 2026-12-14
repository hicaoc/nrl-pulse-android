package com.nrlptt.pttapp.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class LegacySnapshotRepository(private val context: Context) {
    private val preferences = context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE)
    private val migrationRoot = File(context.filesDir, "migrations")
    private val managedDirectories = listOf("history", "tail-tones")

    fun exportSnapshot(): File {
        val temporary = File(migrationRoot, "legacy-v1.tmp")
        val target = File(migrationRoot, "legacy-v1")
        temporary.deleteRecursively()
        val filesRoot = File(temporary, "files")
        filesRoot.mkdirs()
        val fileEntries = JSONArray()
        managedDirectories.forEach { name ->
            val source = File(context.filesDir, name)
            if (!source.exists()) return@forEach
            val destination = File(filesRoot, name)
            source.copyRecursively(destination, overwrite = true)
            destination.walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = file.relativeTo(filesRoot).invariantSeparatorsPath
                fileEntries.put(JSONObject().put("path", relative).put("sha256", sha256(file)))
            }
        }
        val manifest = JSONObject()
            .put("version", 1)
            .put("preferences", encodePreferences(preferences.all))
            .put("files", fileEntries)
        File(temporary, "manifest.json").writeText(manifest.toString())
        target.deleteRecursively()
        if (!temporary.renameTo(target)) throw IllegalStateException("无法完成迁移快照")
        return target
    }

    fun importSnapshot(snapshot: File) {
        val manifest = JSONObject(File(snapshot, "manifest.json").readText())
        require(manifest.getInt("version") == 1) { "不支持的迁移快照版本" }
        val filesRoot = File(snapshot, "files")
        val fileEntries = manifest.optJSONArray("files") ?: JSONArray()
        for (index in 0 until fileEntries.length()) {
            val entry = fileEntries.getJSONObject(index)
            val file = safeChild(filesRoot, entry.getString("path"))
            require(file.isFile && sha256(file) == entry.getString("sha256")) { "迁移文件校验失败" }
        }
        val encodedPreferences = manifest.getJSONArray("preferences")
        val decodedPreferences = decodePreferences(encodedPreferences)
        val rollback = File(migrationRoot, "rollback")
        rollback.deleteRecursively()
        rollback.mkdirs()
        val oldPreferences = preferences.all.toMap()
        try {
            managedDirectories.forEach { name ->
                val current = File(context.filesDir, name)
                if (current.exists()) current.copyRecursively(File(rollback, name), overwrite = true)
            }
            val editor = preferences.edit().clear()
            decodedPreferences.forEach { (key, value) -> editor.putValue(key, value) }
            check(editor.commit()) { "无法恢复设置" }
            managedDirectories.forEach { name ->
                val target = File(context.filesDir, name)
                target.deleteRecursively()
                val source = safeChild(filesRoot, name)
                if (source.exists()) source.copyRecursively(target, overwrite = true)
            }
        } catch (error: Throwable) {
            val restore = preferences.edit().clear()
            oldPreferences.forEach { (key, value) -> restore.putValue(key, value) }
            restore.commit()
            managedDirectories.forEach { name ->
                val target = File(context.filesDir, name)
                target.deleteRecursively()
                val backup = File(rollback, name)
                if (backup.exists()) backup.copyRecursively(target, overwrite = true)
            }
            throw error
        } finally {
            rollback.deleteRecursively()
        }
    }

    private fun encodePreferences(values: Map<String, *>): JSONArray {
        val array = JSONArray()
        values.toSortedMap().forEach { (key, value) ->
            val item = JSONObject().put("key", key)
            when (value) {
                is String -> item.put("type", "string").put("value", value)
                is Int -> item.put("type", "int").put("value", value)
                is Long -> item.put("type", "long").put("value", value)
                is Float -> item.put("type", "float").put("value", value.toDouble())
                is Boolean -> item.put("type", "boolean").put("value", value)
                is Set<*> -> {
                    val strings = value.map { it as String }.sorted()
                    item.put("type", "stringSet").put("value", JSONArray(strings))
                }
                else -> throw IllegalArgumentException("不支持的设置类型：$key")
            }
            array.put(item)
        }
        return array
    }

    private fun decodePreferences(array: JSONArray): Map<String, Any> {
        val result = linkedMapOf<String, Any>()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val key = item.getString("key")
            require(key.isNotBlank() && key !in result) { "无效的迁移设置键" }
            val value = when (item.getString("type")) {
                "string" -> item.getString("value")
                "int" -> item.getInt("value")
                "long" -> item.getLong("value")
                "float" -> item.getDouble("value").toFloat()
                "boolean" -> item.getBoolean("value")
                "stringSet" -> {
                    val values = item.getJSONArray("value")
                    (0 until values.length()).map { values.getString(it) }.toSet()
                }
                else -> throw IllegalArgumentException("无效的迁移设置类型")
            }
            result[key] = value
        }
        return result
    }

    private fun safeChild(root: File, relative: String): File {
        require(relative.isNotBlank() && !relative.startsWith('/') && !relative.split('/').contains(".."))
        val rootPath = root.canonicalPath
        val child = File(root, relative).canonicalFile
        require(child.path == rootPath || child.path.startsWith(rootPath + File.separator))
        return child
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

private fun android.content.SharedPreferences.Editor.putValue(key: String, value: Any?) {
    when (value) {
        null -> putString(key, null)
        is String -> putString(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is Float -> putFloat(key, value)
        is Boolean -> putBoolean(key, value)
        is Set<*> -> putStringSet(key, value.map { it as String }.toSet())
        else -> throw IllegalArgumentException("不支持的设置类型")
    }
}
