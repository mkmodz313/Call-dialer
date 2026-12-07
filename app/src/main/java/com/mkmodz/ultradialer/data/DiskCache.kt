package com.mkmodz.ultradialer.data

import android.content.Context
import java.io.File

/**
 * Remembers contacts and call history on the phone's own storage, so the next time the app opens everything is
 * already there on the very first frame. The fresh data is then loaded quietly in the background.
 * Plain text lines (fields split by U+001F, numbers by U+001E): parsing a thousand contacts takes a few milliseconds.
 */
object DiskCache {
    private const val FS = '\u001f'
    private const val NS = '\u001e'

    private fun clean(s: String?) = (s ?: "").replace('\n', ' ').replace('\r', ' ').replace(FS, ' ').replace(NS, ' ')

    fun saveContacts(ctx: Context, list: List<Contact>) = write(ctx, "contacts.cache") {
        for (c in list) {
            append(c.id.toString()).append(FS)
            append(clean(c.name)).append(FS)
            append(clean(c.photo)).append(FS)
            append(clean(c.photoBig)).append(FS)
            append(c.numbers.joinToString(NS.toString()) { clean(it) })
            append('\n')
        }
    }

    fun loadContacts(ctx: Context): List<Contact>? = read(ctx, "contacts.cache") { lines ->
        lines.mapNotNull { l ->
            val p = l.split(FS)
            if (p.size < 5) return@mapNotNull null
            val id = p[0].toLongOrNull() ?: return@mapNotNull null
            val nums = p[4].split(NS).filter { it.isNotEmpty() }
            if (nums.isEmpty()) return@mapNotNull null
            Contact(id, p[1], nums, p[2].ifEmpty { null }, p[3].ifEmpty { null })
        }
    }

    fun saveLog(ctx: Context, list: List<LogEntry>) = write(ctx, "log.cache") {
        for (e in list) {
            append(e.id.toString()).append(FS)
            append(clean(e.number)).append(FS)
            append(clean(e.name)).append(FS)
            append(e.type.toString()).append(FS)
            append(e.date.toString()).append(FS)
            append(e.duration.toString())
            append('\n')
        }
    }

    fun loadLog(ctx: Context): List<LogEntry>? = read(ctx, "log.cache") { lines ->
        lines.mapNotNull { l ->
            val p = l.split(FS)
            if (p.size < 6) return@mapNotNull null
            LogEntry(
                p[0].toLongOrNull() ?: return@mapNotNull null, p[1], p[2].ifEmpty { null },
                p[3].toIntOrNull() ?: 0, p[4].toLongOrNull() ?: 0L, p[5].toLongOrNull() ?: 0L
            )
        }
    }

    private fun write(ctx: Context, name: String, body: StringBuilder.() -> Unit) {
        try {
            val sb = StringBuilder(64 * 1024)
            sb.body()
            val tmp = File(ctx.filesDir, "$name.tmp")
            tmp.writeText(sb.toString())
            tmp.renameTo(File(ctx.filesDir, name))
        } catch (_: Exception) {
        }
    }

    private fun <T> read(ctx: Context, name: String, parse: (List<String>) -> List<T>): List<T>? = try {
        val f = File(ctx.filesDir, name)
        if (!f.exists()) null else parse(f.readLines().filter { it.isNotEmpty() })
    } catch (_: Exception) {
        null
    }

    fun clear(ctx: Context) {
        File(ctx.filesDir, "contacts.cache").delete()
        File(ctx.filesDir, "log.cache").delete()
    }
}
