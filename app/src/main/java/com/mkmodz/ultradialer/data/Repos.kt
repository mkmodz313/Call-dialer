package com.mkmodz.ultradialer.data

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.mkmodz.ultradialer.util.norm

/** photo = small thumbnail (fast in lists); photoBig = full picture for large avatars. */
data class Contact(val id: Long, val name: String, val numbers: List<String>, val photo: String?, val photoBig: String? = null)

data class LogEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val date: Long,
    val duration: Long,
)

object ContactsRepo {
    private class Builder(val id: Long, val name: String, val photo: String?, val big: String?) {
        val numbers = mutableListOf<String>()
    }

    fun load(ctx: Context): List<Contact> {
        val map = LinkedHashMap<Long, Builder>()
        val proj = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI, Phone.PHOTO_URI)
        ctx.contentResolver.query(
            Phone.CONTENT_URI, proj, null, null, "${Phone.DISPLAY_NAME} COLLATE NOCASE ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val num = c.getString(2) ?: continue
                val name = (c.getString(1) ?: "").ifBlank { num }
                val b = map.getOrPut(id) { Builder(id, name, c.getString(3) ?: c.getString(4), c.getString(4)) }
                if (b.numbers.none { norm(it) == norm(num) }) b.numbers.add(num)
            }
        }
        return map.values.map { Contact(it.id, it.name, it.numbers.toList(), it.photo, it.big) }
            .sortedBy { it.name.lowercase() }
    }

    fun isKnown(ctx: Context, number: String): Boolean = lookup(ctx, number) != null

    /** Returns (name, photoUri) for a number or null when it is not a saved contact. */
    fun lookup(ctx: Context, number: String): Pair<String, String?>? {
        if (number.isBlank()) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_URI),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) Pair(c.getString(0) ?: number, c.getString(1)) else null }
        } catch (e: Exception) {
            null
        }
    }

    fun delete(ctx: Context, id: Long): Boolean = try {
        ctx.contentResolver.delete(
            android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id), null, null
        ) > 0
    } catch (e: Exception) {
        false
    }
}

object CallLogRepo {
    fun load(ctx: Context, limit: Int = 500): List<LogEntry> {
        val out = mutableListOf<LogEntry>()
        val proj = arrayOf(
            CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION,
        )
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI, proj, null, null, "${CallLog.Calls.DATE} DESC"
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out.add(
                    LogEntry(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2)?.takeIf { it.isNotBlank() },
                        c.getInt(3), c.getLong(4), c.getLong(5),
                    )
                )
            }
        }
        return out
    }

    fun delete(ctx: Context, id: Long): Boolean = try {
        ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID}=?", arrayOf(id.toString())) > 0
    } catch (e: Exception) {
        false
    }

    fun clear(ctx: Context): Boolean = try {
        ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
        true
    } catch (e: Exception) {
        false
    }
}
