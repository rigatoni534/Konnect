package com.konnect.app.telephony

import android.database.MatrixCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmsMappingTest {
    private fun cursor(vararg rows: Array<Any?>) =
        MatrixCursor(SmsMapping.PROJECTION).also { c -> rows.forEach { c.addRow(it) } }

    // _id, thread_id, address, body, date, type, read
    private val rows = arrayOf<Array<Any?>>(
        arrayOf(5, 2, "+1 555 010 2222", "newest in thread 2", 5000L, 1, 0),
        arrayOf(4, 1, "+15550101111", "I replied", 4000L, 2, 1),
        arrayOf(3, 1, "+15550101111", "hello", 3000L, 1, 0),
        arrayOf(2, 3, "Bank", "draft ignored", 2500L, 3, 1),
        arrayOf(1, 2, "+1 555 010 2222", "older", 1000L, 1, 1),
    )

    @Test
    fun threads_takeNewestPerThread_andFlagUnread() {
        val threads = SmsMapping.threads(cursor(*rows), 10) { if (it.endsWith("1111")) "Alex" else "" }
        assertEquals(listOf(2L, 1L), threads.map { it.threadId })
        assertEquals("newest in thread 2", threads[0].snippet)
        assertTrue(threads[0].unread)
        // Newest message in thread 1 is ours, but an older incoming one is still unread.
        assertEquals("I replied", threads[1].snippet)
        assertTrue(threads[1].unread)
        assertEquals("Alex", threads[1].name)
    }

    @Test
    fun threads_respectLimit() {
        assertEquals(1, SmsMapping.threads(cursor(*rows), 1).size)
    }

    @Test
    fun messages_areOldestFirst_andMapDirection() {
        val msgs = SmsMapping.messages(cursor(rows[1], rows[2]), 100)
        assertEquals(listOf(3L, 4L), msgs.map { it.id })
        assertFalse(msgs[0].outgoing)
        assertTrue(msgs[1].outgoing)
        assertTrue(msgs[1].read)
        assertEquals("hello", msgs[0].body)
    }

    @Test
    fun messages_keepOnlyNewestWhenOverLimit() {
        val msgs = SmsMapping.messages(cursor(*rows), 2)
        assertEquals(listOf(4L, 5L), msgs.map { it.id })
    }

    @Test
    fun nullColumns_dontCrash() {
        val msgs = SmsMapping.messages(cursor(arrayOf(1, 1, null, null, null, 1, null)), 10)
        assertEquals("", msgs.single().body)
    }

    @Test
    fun addressesMatchRegardlessOfFormatting() {
        assertTrue(sameAddress("+1 (555) 010-1111", "5550101111"))
        assertFalse(sameAddress("5550101111", "5550102222"))
        assertTrue(sameAddress("Bank", "bank"))
        assertFalse(sameAddress("", ""))
    }
}
