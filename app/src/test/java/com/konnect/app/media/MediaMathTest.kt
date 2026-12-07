package com.konnect.app.media

import com.konnect.app.core.MediaInfo
import com.konnect.app.core.NotifAction
import com.konnect.app.service.NotifActionExport
import com.konnect.app.service.RawAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMathTest {
    private val base = MediaInfo(title = "Song", durationMs = 200_000, positionMs = 10_000, playing = true)

    @Test fun extrapolatesWhilePlaying() {
        assertEquals(15_000, MediaMath.position(base, receivedAt = 1_000, now = 6_000))
    }

    @Test fun honoursSpeed() {
        assertEquals(20_000, MediaMath.position(base.copy(speed = 2f), receivedAt = 0, now = 5_000))
    }

    @Test fun doesNotMoveWhenPaused() {
        assertEquals(10_000, MediaMath.position(base.copy(playing = false), receivedAt = 0, now = 60_000))
    }

    @Test fun clampsToDuration() {
        assertEquals(200_000, MediaMath.position(base, receivedAt = 0, now = 1_000_000))
    }

    @Test fun unknownDurationIsNotClamped() {
        assertEquals(110_000, MediaMath.position(base.copy(durationMs = 0), receivedAt = 0, now = 100_000))
    }

    @Test fun ignoresSenderClock() {
        // `at` is the other device's wall clock and must not matter.
        assertEquals(
            MediaMath.position(base.copy(at = 1), 0, 3_000),
            MediaMath.position(base.copy(at = 99_999_999_999), 0, 3_000),
        )
    }

    @Test fun clockGoingBackwardsDoesNotRewind() {
        assertEquals(10_000, MediaMath.position(base, receivedAt = 5_000, now = 1_000))
    }

    @Test fun artKeyChangesWithTrackOrArtPresence() {
        val k = MediaMath.artKey("A", "B", "C", true)
        assertEquals(k, MediaMath.artKey("A", "B", "C", true))
        assertNotEquals(k, MediaMath.artKey("A2", "B", "C", true))
        assertNotEquals(k, MediaMath.artKey("A", "B", "C", false))
    }

    @Test fun artChangedDetection() {
        val k = MediaMath.artKey("A", "B", "C", true)
        assertTrue(MediaMath.artChanged(null, k))
        assertFalse(MediaMath.artChanged(k, k))
        assertTrue(MediaMath.artChanged(k, MediaMath.artKey("X", "B", "C", true)))
    }

    @Test fun formatsTime() {
        assertEquals("0:00", MediaMath.formatTime(-5))
        assertEquals("1:05", MediaMath.formatTime(65_000))
        assertEquals("1:02:03", MediaMath.formatTime(3_723_000))
    }

    // ---- notification action export

    private fun raw(i: Int, title: String? = "T$i", intent: Boolean = true, semantic: Int = 0, free: Boolean = false) =
        RawAction(i, title, intent, semantic, free)

    @Test fun exportSkipsUnusableActions() {
        val out = NotifActionExport.select(
            listOf(raw(0, intent = false), raw(1, title = " "), raw(2, title = null), raw(3, semantic = 10), raw(4)),
        )
        assertEquals(listOf(NotifAction(4, "T4", false)), out)
    }

    @Test fun exportPutsReplyFirstAndKeepsOriginalIndex() {
        val out = NotifActionExport.select(listOf(raw(0), raw(1), raw(2), raw(3, "Reply", free = true)))
        assertEquals(3, out.size)
        assertEquals(NotifAction(3, "Reply", true), out[0])
        assertEquals(listOf(0, 1), out.drop(1).map { it.index })
    }

    @Test fun exportCapsAtThree() {
        assertEquals(3, NotifActionExport.select((0..9).map { raw(it) }).size)
    }
}
