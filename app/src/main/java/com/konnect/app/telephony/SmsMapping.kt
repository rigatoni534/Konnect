package com.konnect.app.telephony

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import com.konnect.app.core.Sms
import com.konnect.app.core.SmsThread
import com.konnect.app.device.Permissions
import java.util.concurrent.ConcurrentHashMap

/** Pure mapping from `content://sms` rows to protocol objects (unit-tested with a MatrixCursor). */
internal object SmsMapping {
    val SMS_URI: Uri = Uri.parse("content://sms")

    val PROJECTION = arrayOf("_id", "thread_id", "address", "body", "date", "type", "read")

    private const val TYPE_DRAFT = 3

    /** Sent, outbox, failed and queued all belong to this phone's user. */
    fun isOutgoing(type: Int) = type == 2 || type == 4 || type == 5 || type == 6

    private fun Cursor.long(name: String): Long {
        val i = getColumnIndex(name)
        return if (i < 0 || isNull(i)) 0L else getLong(i)
    }

    private fun Cursor.string(name: String): String {
        val i = getColumnIndex(name)
        return if (i < 0 || isNull(i)) "" else getString(i) ?: ""
    }

    /** The row the cursor currently points at, or null for drafts. */
    fun sms(c: Cursor, nameOf: (String) -> String = { "" }): Sms? {
        val type = c.long("type").toInt()
        if (type == TYPE_DRAFT) return null
        val address = c.string("address")
        return Sms(
            id = c.long("_id"),
            threadId = c.long("thread_id"),
            address = address,
            body = c.string("body"),
            date = c.long("date"),
            outgoing = isOutgoing(type),
            read = c.long("read") != 0L || isOutgoing(type),
            name = nameOf(address),
        )
    }

    /**
     * Newest message per thread from a cursor sorted by date DESC. A thread is unread when any of
     * its (scanned) incoming messages is unread. Returns at most [limit] threads, newest first.
     */
    fun threads(c: Cursor, limit: Int, nameOf: (String) -> String = { "" }): List<SmsThread> {
        val byThread = LinkedHashMap<Long, SmsThread>()
        while (c.moveToNext()) {
            val m = sms(c) ?: continue
            val existing = byThread[m.threadId]
            if (existing == null) {
                if (byThread.size >= limit) continue
                byThread[m.threadId] = SmsThread(
                    threadId = m.threadId,
                    address = m.address,
                    name = nameOf(m.address),
                    snippet = m.body,
                    date = m.date,
                    unread = !m.outgoing && !m.read,
                )
            } else if (!m.outgoing && !m.read && !existing.unread) {
                byThread[m.threadId] = existing.copy(unread = true)
            }
        }
        return byThread.values.toList()
    }

    /** Messages from a cursor sorted DESC, returned oldest -> newest, at most [limit]. */
    fun messages(c: Cursor, limit: Int, nameOf: (String) -> String = { "" }): List<Sms> {
        val out = ArrayList<Sms>()
        while (out.size < limit && c.moveToNext()) sms(c, nameOf)?.let(out::add)
        out.reverse()
        return out
    }

    /** Runs a query with a `LIMIT` suffix on the sort order, falling back to an unlimited one. */
    fun query(
        resolver: ContentResolver,
        selection: String?,
        args: Array<String>?,
        sort: String,
        limit: Int,
    ): Cursor? =
        runCatching { resolver.query(SMS_URI, PROJECTION, selection, args, "$sort LIMIT $limit") }.getOrNull()
            ?: runCatching { resolver.query(SMS_URI, PROJECTION, selection, args, sort) }.getOrNull()
}

/** Cached contact-name lookups by phone number. */
internal class ContactNames(private val context: Context) {
    private val cache = ConcurrentHashMap<String, String>()

    fun clear() = cache.clear()

    fun nameFor(address: String): String {
        if (address.isBlank() || address.any { it.isLetter() }) return ""
        cache[address]?.let { return it }
        if (!Permissions.contactsGranted(context)) return ""
        val name = runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull().orEmpty()
        cache[address] = name
        return name
    }
}

/** Same phone number regardless of formatting (+1 (555) 010-1234 == 5550101234). */
internal fun normalizeAddress(address: String): String {
    if (address.any { it.isLetter() }) return address.trim().lowercase()
    val digits = address.filter { it.isDigit() }
    return if (digits.length > 10) digits.takeLast(10) else digits
}

internal fun sameAddress(a: String, b: String): Boolean {
    val x = normalizeAddress(a)
    return x.isNotEmpty() && x == normalizeAddress(b)
}
