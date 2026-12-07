package com.konnect.app.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import com.konnect.app.KonnectApp
import com.konnect.app.core.Action
import com.konnect.app.core.MediaInfo
import com.konnect.app.core.Packet
import com.konnect.app.device.ControlResult
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.ui.widget.KonnectWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/** Reads this device's active media session and sends Packet.NowPlaying. */
class NowPlayingHost(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _local = MutableStateFlow<MediaInfo?>(null)
    /** What's playing here (only tracked while a link is up); the widget shows it for "This device". */
    val local: StateFlow<MediaInfo?> = _local.asStateFlow()

    // All of the below is touched on the main thread only (except [controller], read by control()).
    private var running = false
    private var manager: MediaSessionManager? = null
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    @Volatile private var controller: MediaController? = null
    private var lastSentArtKey: String? = null
    private var sentSomething = false

    private val component get() = ComponentName(context, NotificationMirrorService::class.java)

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = scheduleSend()
        override fun onPlaybackStateChanged(state: PlaybackState?) = scheduleSend()
        override fun onSessionDestroyed() {
            main.post { runCatching { pickSession() } }
        }
    }

    private val sendRunnable = Runnable { runCatching { sendNow() } }

    /** A link came up: send what's playing now and start watching. */
    fun onConnected() {
        main.post { runCatching { start() } }
    }

    fun onDisconnected() {
        main.post { runCatching { stop(sendCleared = false) } }
    }

    private fun enabled() =
        KonnectApp.instance.prefs.settings.value.nowPlaying && NotificationMirrorService.isEnabled(context)

    private fun start() {
        stop(sendCleared = false)
        if (!enabled()) return
        val m = context.getSystemService(MediaSessionManager::class.java) ?: return
        val l = MediaSessionManager.OnActiveSessionsChangedListener { list -> pickSession(list) }
        try {
            m.addOnActiveSessionsChangedListener(l, component, main)
        } catch (e: SecurityException) {
            return // notification access isn't really granted
        }
        manager = m
        listener = l
        running = true
        lastSentArtKey = null
        pickSession()
    }

    private fun stop(sendCleared: Boolean) {
        main.removeCallbacks(sendRunnable)
        runCatching { controller?.unregisterCallback(callback) }
        controller = null
        runCatching { listener?.let { manager?.removeOnActiveSessionsChangedListener(it) } }
        listener = null
        manager = null
        val wasRunning = running
        running = false
        if (sendCleared && wasRunning && sentSomething) KonnectApp.instance.connection.sendPacket(Packet.NowPlayingCleared)
        sentSomething = false
        lastSentArtKey = null
        publishLocal(null)
    }

    private fun sessions(): List<MediaController> =
        runCatching { manager?.getActiveSessions(component) }.getOrNull().orEmpty()

    private fun pickSession(list: List<MediaController>? = null) {
        if (!running) return
        select(list ?: sessions())
        scheduleSend()
    }

    /** Switches to the best session of [all] (the first playing one, else the first). */
    private fun select(all: List<MediaController>) {
        val best = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull()
        val current = controller
        if (best?.sessionToken != current?.sessionToken) {
            runCatching { current?.unregisterCallback(callback) }
            controller = best
            runCatching { best?.registerCallback(callback, main) }
        }
    }

    private fun publishLocal(info: MediaInfo?) {
        val before = _local.value
        _local.value = info
        if (before?.title != info?.title || before?.playing != info?.playing || before?.artKey != info?.artKey) {
            scope.launch { KonnectWidget.refresh(context) }
        }
    }

    private fun scheduleSend() {
        main.removeCallbacks(sendRunnable)
        main.postDelayed(sendRunnable, DEBOUNCE_MS)
    }

    private fun sendNow() {
        if (!running) return
        if (!enabled()) {
            stop(sendCleared = true)
            return
        }
        // Playing sessions can change without the session list changing, so re-pick when idle ones exist.
        if (controller?.playbackState?.state != PlaybackState.STATE_PLAYING) select(sessions())
        val c = controller
        if (c == null) {
            if (sentSomething) KonnectApp.instance.connection.sendPacket(Packet.NowPlayingCleared)
            sentSomething = false
            lastSentArtKey = null
            publishLocal(null)
            return
        }
        val meta = c.metadata
        val ps = c.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        if (title.isBlank() && meta == null) {
            // Nothing useful from this session yet.
            return
        }
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val bitmap = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val key = MediaMath.artKey(title, artist, album, bitmap != null)
        val art = if (MediaMath.artChanged(lastSentArtKey, key) && bitmap != null) encodeArt(bitmap) else null
        val playing = ps?.state == PlaybackState.STATE_PLAYING
        val info = MediaInfo(
            title = title.take(300),
            artist = artist.take(300),
            album = album.take(300),
            app = appLabel(c.packageName),
            art = art,
            artKey = key,
            durationMs = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0),
            positionMs = positionOf(ps),
            playing = playing,
            speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            at = System.currentTimeMillis(),
            canSeek = ps != null && ps.actions and PlaybackState.ACTION_SEEK_TO != 0L,
        )
        publishLocal(info.copy(art = null))
        lastSentArtKey = key
        sentSomething = true
        KonnectApp.instance.connection.sendPacket(Packet.NowPlaying(info))
    }

    /** The position as of now: the state's snapshot plus the time since it was taken. */
    private fun positionOf(ps: PlaybackState?): Long {
        if (ps == null || ps.position < 0) return 0
        if (ps.state != PlaybackState.STATE_PLAYING) return ps.position
        val elapsed = SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime
        return ps.position + (elapsed.coerceAtLeast(0) * ps.playbackSpeed).toLong()
    }

    private fun appLabel(pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun encodeArt(src: Bitmap): String? = runCatching {
        val max = 256
        val scale = minOf(1f, max.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
        } else src
        // Some bitmaps are hardware-backed or have alpha; JPEG wants software ARGB/RGB.
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        ByteArrayOutputStream().use {
            soft.compress(Bitmap.CompressFormat.JPEG, 80, it)
            Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
        }
    }.getOrNull()

    private fun activeController(): MediaController? {
        controller?.let { return it }
        // Not watching (setting off, or no link yet) but a command still arrived: look once.
        if (!NotificationMirrorService.isEnabled(context)) return null
        val m = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val all = runCatching { m.getActiveSessions(component) }.getOrNull().orEmpty()
        return all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull()
    }

    /**
     * Runs MEDIA_PLAY_PAUSE / MEDIA_NEXT / MEDIA_PREVIOUS / MEDIA_SEEK (value = seconds) on the
     * active media session. Returns null when there's no session, so Controls falls back to keys.
     */
    fun control(action: Action, value: Float?): ControlResult? = try {
        val c = activeController()
        val t = c?.transportControls
        if (c == null || t == null) null else when (action) {
            Action.MEDIA_PLAY_PAUSE -> {
                if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                    t.pause()
                    ControlResult(true, "Paused")
                } else {
                    t.play()
                    ControlResult(true, "Playing")
                }
            }
            Action.MEDIA_NEXT -> { t.skipToNext(); ControlResult(true, "Next track") }
            Action.MEDIA_PREVIOUS -> { t.skipToPrevious(); ControlResult(true, "Previous track") }
            Action.MEDIA_SEEK -> {
                val ms = ((value ?: 0f).coerceAtLeast(0f) * 1000).toLong()
                t.seekTo(ms)
                ControlResult(true, "Seeked")
            }
            else -> null
        }
    } catch (e: SecurityException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}
