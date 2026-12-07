package com.konnect.app.telephony

import com.konnect.app.core.Sms
import com.konnect.app.ui.screens.messages.ChatRow
import com.konnect.app.ui.screens.messages.buildChatRows
import com.konnect.app.ui.screens.messages.formatListTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

class ChatRowsTest {
    private val zone = ZoneOffset.UTC
    private fun at(day: Int, hour: Int, min: Int = 0) =
        ZonedDateTime.of(2026, 12, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun sms(id: Long, date: Long, out: Boolean) = Sms(id, 1, "x", "m$id", date, out)

    @Test
    fun groupsRunsAndAddsDayHeaders() {
        val now = at(7, 12)
        val rows = buildChatRows(
            listOf(sms(1, at(6, 9), false), sms(2, at(6, 9, 1), false), sms(3, at(6, 9, 2), true), sms(4, at(7, 8), true)),
            emptyMap(), now, zone, Locale.US,
        )
        assertEquals(listOf("Yesterday", "Today"), rows.filterIsInstance<ChatRow.Day>().map { it.label })
        val b = rows.filterIsInstance<ChatRow.Bubble>()
        assertTrue(b[0].first); assertFalse(b[0].last)
        assertFalse(b[1].first); assertTrue(b[1].last)
        assertTrue(b[2].first && b[2].last)
        assertTrue(b[3].first && b[3].last)
    }

    @Test
    fun listTimeFormats() {
        val now = at(7, 12)
        assertEquals("Yesterday", formatListTime(at(6, 20), now, zone, Locale.US))
        assertEquals("Fri", formatListTime(at(4, 20), now, zone, Locale.US))
        assertEquals("Nov 3", formatListTime(ZonedDateTime.of(2026, 11, 3, 1, 0, 0, 0, zone).toInstant().toEpochMilli(), now, zone, Locale.US))
        assertEquals("", formatListTime(0, now, zone, Locale.US))
    }
}
