package com.hwface.editor.data

import android.content.Context
import java.io.File

data class RecentItem(val name: String, val size: Long, val time: Long, val thumb: ByteArray? = null)

/** Recently opened faces, copied into the app's own files folder (scoped storage friendly). */
class RecentStore(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = ctx.getSharedPreferences("recent_faces", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "recent").apply { mkdirs() }

    private fun safe(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]+"), "_").take(80).ifEmpty { "face.hwt" }

    private fun thumbFile(name: String): File = File(dir, safe(name) + ".thumb.png")

    fun list(): List<RecentItem> {
        val raw = prefs.getString("items", "") ?: ""
        return raw.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 3) null else {
                val size = p[1].toLongOrNull() ?: 0L
                val time = p[2].toLongOrNull() ?: 0L
                if (File(dir, safe(p[0])).exists()) {
                    val tf = thumbFile(p[0])
                    RecentItem(p[0], size, time, if (tf.exists()) try { tf.readBytes() } catch (e: Exception) { null } else null)
                } else null
            }
        }
    }

    private fun write(items: List<RecentItem>) {
        prefs.edit().putString("items", items.take(10).joinToString("\n") { "${it.name}|${it.size}|${it.time}" }).apply()
    }

    fun save(name: String, bytes: ByteArray) {
        val items = list().filter { it.name != name }.toMutableList()
        items.add(0, RecentItem(name, bytes.size.toLong(), System.currentTimeMillis()))
        val kept = items.take(10)
        for (old in list()) if (kept.none { it.name == old.name }) {
            File(dir, safe(old.name)).delete()
            thumbFile(old.name).delete()
        }
        write(kept)
        try {
            File(dir, safe(name)).writeBytes(bytes)
        } catch (e: Exception) {
            // ignore: recents are a convenience
        }
    }

    fun saveThumb(name: String, png: ByteArray) {
        try {
            thumbFile(name).writeBytes(png)
        } catch (e: Exception) {
            // ignore: a missing picture only shows a placeholder
        }
    }

    fun load(name: String): ByteArray? {
        val f = File(dir, safe(name))
        return if (f.exists()) f.readBytes() else null
    }

    fun remove(name: String) {
        write(list().filter { it.name != name })
        File(dir, safe(name)).delete()
        thumbFile(name).delete()
    }
}
