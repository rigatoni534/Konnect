package com.konnect.app.media

import com.konnect.app.core.MediaInfo

/** Pure helpers for now-playing, kept apart from Android classes so they're unit-testable. */
object MediaMath {
    /**
     * Where playback is now. Extrapolates from the local time the packet [receivedAt] arrived (both
     * times from the same monotonic clock), not from [MediaInfo.at], since the two devices' wall
     * clocks differ. Clamped to the duration when it's known.
     */
    fun position(info: MediaInfo, receivedAt: Long, now: Long): Long {
        var p = info.positionMs
        if (info.playing) p += ((now - receivedAt).coerceAtLeast(0) * info.speed).toLong()
        if (info.durationMs > 0) p = p.coerceAtMost(info.durationMs)
        return p.coerceAtLeast(0)
    }

    /** Identifies the art for a track; includes whether art exists so late-arriving art counts as a change. */
    fun artKey(title: String, artist: String, album: String, hasArt: Boolean): String =
        "${(title + "\u0000" + artist + "\u0000" + album).hashCode().toUInt().toString(16)}${if (hasArt) "a" else "n"}"

    /** Art only needs sending when its key differs from the last one sent. */
    fun artChanged(lastSentKey: String?, key: String) = lastSentKey != key

    /** "1:05" / "1:02:03". */
    fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
