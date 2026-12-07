package com.konnect.app.ui.screens.messages

import com.konnect.app.core.Sms
import com.konnect.app.telephony.SendInfo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal sealed interface ChatRow {
    val key: String

    data class Day(val label: String, val day: Long) : ChatRow {
        override val key get() = "day$day"
    }

    /**
     * One bubble. [first]/[last] mark its place in a run of messages from the same side sent within
     * a few minutes of each other; the time is shown under [last].
     */
    data class Bubble(
        val sms: Sms,
        val send: SendInfo?,
        val first: Boolean,
        val last: Boolean,
        val time: String,
    ) : ChatRow {
        override val key get() = "m${sms.id}"
    }
}

private const val GROUP_GAP_MS = 5 * 60_000L

/** Chat rows for [messages] (oldest first): bubbles grouped by sender and separated by day headers. */
internal fun buildChatRows(
    messages: List<Sms>,
    sending: Map<Long, SendInfo>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): List<ChatRow> {
    val rows = ArrayList<ChatRow>()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    val dayFmt = DateTimeFormatter.ofPattern("EEEE, MMM d", locale)
    val dayYearFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)

    fun day(sms: Sms) = Instant.ofEpochMilli(sms.date).atZone(zone).toLocalDate()

    messages.forEachIndexed { i, sms ->
        val d = day(sms)
        val prev = messages.getOrNull(i - 1)
        val next = messages.getOrNull(i + 1)
        if (prev == null || day(prev) != d) {
            val label = when {
                d == today -> "Today"
                d == today.minusDays(1) -> "Yesterday"
                d.year == today.year -> dayFmt.format(d)
                else -> dayYearFmt.format(d)
            }
            rows += ChatRow.Day(label, d.toEpochDay())
        }
        fun joined(a: Sms?, b: Sms?) =
            a != null && b != null && a.outgoing == b.outgoing && day(a) == day(b) &&
                kotlin.math.abs(b.date - a.date) <= GROUP_GAP_MS
        rows += ChatRow.Bubble(
            sms = sms,
            send = if (sms.id < 0) sending[-sms.id] else null,
            first = !joined(prev, sms),
            last = !joined(sms, next),
            time = timeFmt.format(Instant.ofEpochMilli(sms.date).atZone(zone)),
        )
    }
    return rows
}

/** "10:42 AM" today, "Yesterday", "Tue", "Mar 3" or "Mar 3, 2025". */
internal fun formatListTime(
    date: Long,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    if (date <= 0) return ""
    val d = Instant.ofEpochMilli(date).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        d == today -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
            .format(Instant.ofEpochMilli(date).atZone(zone))
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today.minusDays(7)) && !d.isAfter(today) -> DateTimeFormatter.ofPattern("EEE", locale).format(d)
        d.year == today.year -> DateTimeFormatter.ofPattern("MMM d", locale).format(d)
        else -> DateTimeFormatter.ofPattern("MMM d, yyyy", locale).format(d)
    }
}
