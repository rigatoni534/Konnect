package com.konnect.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.konnect.app.KonnectApp
import com.konnect.app.core.Action
import com.konnect.app.core.MediaInfo
import com.konnect.app.core.Packet
import com.konnect.app.core.unb64
import com.konnect.app.ui.widget.KonnectWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Holds what's playing on the other device and sends it playback commands. */
class NowPlayingViewer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _media = MutableStateFlow<MediaInfo?>(null)
    val media: StateFlow<MediaInfo?> = _media.asStateFlow()

    private val _art = MutableStateFlow<ImageBitmap?>(null)
    val art: StateFlow<ImageBitmap?> = _art.asStateFlow()

    /** The art as a plain bitmap, for the widget. */
    @Volatile var artBitmap: Bitmap? = null
        private set

    @Volatile private var receivedAt = 0L
    private var artKey = ""

    private val connection get() = KonnectApp.instance.connection

    /** NowPlaying / NowPlayingCleared from the other device. Runs on the connection thread. */
    fun onPacket(p: Packet) {
        when (p) {
            is Packet.NowPlaying -> update(p.media)
            Packet.NowPlayingCleared -> clear()
            else -> Unit
        }
    }

    fun onDisconnected() = clear()

    @Synchronized
    private fun update(info: MediaInfo) {
        val before = _media.value
        val art = info.art
        if (art != null) {
            val bmp = runCatching { art.unb64().let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
            setArt(bmp)
        } else if (info.artKey != artKey) {
            setArt(null)
        }
        artKey = info.artKey
        receivedAt = SystemClock.elapsedRealtime()
        _media.value = info
        if (before == null || before.title != info.title || before.artist != info.artist ||
            before.playing != info.playing || before.artKey != info.artKey
        ) refreshWidget()
    }

    @Synchronized
    private fun clear() {
        val had = _media.value != null
        artKey = ""
        setArt(null)
        _media.value = null
        if (had) refreshWidget()
    }

    private fun setArt(bmp: Bitmap?) {
        artBitmap = bmp
        _art.value = bmp?.asImageBitmap()
    }

    private fun refreshWidget() {
        scope.launch { KonnectWidget.refresh(context) }
    }

    /** Playback position now, in ms, extrapolated from when [info] arrived. */
    fun positionNow(info: MediaInfo): Long = MediaMath.position(info, receivedAt, SystemClock.elapsedRealtime())

    fun playPause() {
        _media.value?.let {
            // Flip right away so the button responds; the real state follows from the other device.
            val pos = positionNow(it)
            receivedAt = SystemClock.elapsedRealtime()
            _media.value = it.copy(playing = !it.playing, positionMs = pos)
        }
        connection.sendCommand(Action.MEDIA_PLAY_PAUSE)
    }

    fun next() = connection.sendCommand(Action.MEDIA_NEXT)

    fun previous() = connection.sendCommand(Action.MEDIA_PREVIOUS)

    fun seekTo(ms: Long) {
        _media.value?.let {
            receivedAt = SystemClock.elapsedRealtime()
            _media.value = it.copy(positionMs = ms)
        }
        connection.sendCommand(Action.MEDIA_SEEK, ms / 1000f)
    }
}
