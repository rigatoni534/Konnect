package com.konnect.app.remote

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.konnect.app.KonnectApp
import com.konnect.app.adb.ShellResult
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.unb64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** The "controlling" side: holds what the other device streams to us. */
class RemoteViewer(private val context: Context) {
    data class Frame(val image: ImageBitmap, val sourceWidth: Int, val sourceHeight: Int)

    private val _screen = MutableStateFlow<Frame?>(null)
    val screen: StateFlow<Frame?> = _screen.asStateFlow()
    private val _screenActive = MutableStateFlow(false)
    val screenActive: StateFlow<Boolean> = _screenActive.asStateFlow()

    private val _camera = MutableStateFlow<ImageBitmap?>(null)
    val camera: StateFlow<ImageBitmap?> = _camera.asStateFlow()
    private val _cameraActive = MutableStateFlow(false)
    val cameraActive: StateFlow<Boolean> = _cameraActive.asStateFlow()

    private val _featureStates = MutableStateFlow<Map<RemoteFeature, Packet.RemoteState>>(emptyMap())
    /** Last RemoteState the other device sent per feature (e.g. "Waiting for permission"). */
    val featureStates: StateFlow<Map<RemoteFeature, Packet.RemoteState>> = _featureStates.asStateFlow()

    private val _lastPhoto = MutableStateFlow<ImageBitmap?>(null)
    val lastPhoto: StateFlow<ImageBitmap?> = _lastPhoto.asStateFlow()

    private val ids = AtomicLong(1)
    private val pendingShell = ConcurrentHashMap<Long, CompletableDeferred<ShellResult>>()

    private val conn get() = KonnectApp.instance.connection

    // ---------------------------------------------------------------- outgoing

    suspend fun runRemoteShell(command: String): ShellResult {
        if (!conn.isConnected) return ShellResult("Not connected", -1)
        val id = ids.getAndIncrement()
        val d = CompletableDeferred<ShellResult>()
        pendingShell[id] = d
        conn.sendPacket(Packet.ShellRequest(id, command))
        return withTimeoutOrNull(75_000) { d.await() }.also { pendingShell.remove(id) }
            ?: ShellResult("No answer from the other device (timed out)", -1)
    }

    fun startScreen() {
        _screenActive.value = true
        conn.sendPacket(Packet.ScreenStart(maxWidth = 900))
    }

    fun stopScreen() {
        _screenActive.value = false
        _screen.value = null
        conn.sendPacket(Packet.ScreenStop)
    }

    fun input(i: Packet.ScreenInput) = conn.sendPacket(i)

    fun startCamera(front: Boolean) {
        _cameraActive.value = true
        conn.sendPacket(Packet.CameraStart(front))
    }

    fun stopCamera() {
        _cameraActive.value = false
        _camera.value = null
        conn.sendPacket(Packet.CameraStop)
    }

    fun takePhoto() = conn.sendPacket(Packet.CameraTakePhoto)

    // ---------------------------------------------------------------- incoming

    fun onShellResponse(p: Packet.ShellResponse) {
        pendingShell.remove(p.id)?.complete(ShellResult(p.output, p.exitCode))
    }

    fun onScreenFrame(p: Packet.ScreenFrame) {
        if (!_screenActive.value) return
        decode(p.jpeg)?.let { _screen.value = Frame(it, p.width, p.height) }
    }

    fun onCameraFrame(p: Packet.CameraFrame) {
        if (!_cameraActive.value) return
        decode(p.jpeg)?.let { _camera.value = it }
    }

    fun onPhoto(p: Packet.CameraPhoto, from: String) {
        val bytes = p.jpeg.unb64()
        _lastPhoto.value = decode(p.jpeg)
        val name = "Konnect_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(p.time)) + ".jpg"
        val saved = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Konnect")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        }.isSuccess
        conn.postMessage(if (saved) "Photo from $from saved to Pictures/Konnect" else "Couldn't save the photo")
    }

    fun onRemoteState(p: Packet.RemoteState) {
        when (p.feature) {
            RemoteFeature.SCREEN -> if (!p.active) { _screenActive.value = false; _screen.value = null }
            RemoteFeature.CAMERA -> if (!p.active) { _cameraActive.value = false; _camera.value = null }
            RemoteFeature.SHELL, RemoteFeature.MESSAGES, RemoteFeature.PHOTOS -> Unit
        }
        _featureStates.value = _featureStates.value + (p.feature to p)
        if (p.message.isNotBlank()) conn.postMessage(p.message)
    }

    fun reset() {
        _screenActive.value = false
        _screen.value = null
        _cameraActive.value = false
        _camera.value = null
        _featureStates.value = emptyMap()
        pendingShell.values.forEach { it.complete(ShellResult("Disconnected", -1)) }
        pendingShell.clear()
    }

    private fun decode(b64: String): ImageBitmap? = runCatching {
        val bytes = b64.unb64()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}
