package com.konnect.app.remote

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.adb.AdbClient
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.ScreenInputType
import com.konnect.app.core.b64
import com.konnect.app.service.ActionReceiver
import com.konnect.app.service.Alerts
import com.konnect.app.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The "being controlled" side of remote features: answers shell requests, streams the screen
 * and the camera to the paired device. Every feature needs this device's consent first.
 */
class RemoteHost(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app get() = KonnectApp.instance
    private val grants = ConcurrentHashMap<RemoteFeature, Long>()

    private var screenJob: Job? = null
    @Volatile private var screenW = 0
    @Volatile private var screenH = 0

    // ------------------------------------------------------------------ consent

    fun isAllowed(f: RemoteFeature): Boolean {
        val s = app.prefs.settings.value
        val always = when (f) {
            RemoteFeature.SHELL -> s.allowRemoteShell
            RemoteFeature.SCREEN -> s.allowRemoteScreen
            RemoteFeature.CAMERA -> s.allowRemoteCamera
            RemoteFeature.MESSAGES -> s.allowRemoteMessages
            RemoteFeature.PHOTOS -> s.allowRemotePhotos
        }
        return always || (grants[f] ?: 0) > System.currentTimeMillis()
    }

    /** "Allow once" lasts 15 minutes. */
    fun grant(f: RemoteFeature, always: Boolean) {
        if (always) {
            app.prefs.updateSettings {
                when (f) {
                    RemoteFeature.SHELL -> it.copy(allowRemoteShell = true)
                    RemoteFeature.SCREEN -> it.copy(allowRemoteScreen = true)
                    RemoteFeature.CAMERA -> it.copy(allowRemoteCamera = true)
                    RemoteFeature.MESSAGES -> it.copy(allowRemoteMessages = true)
                    RemoteFeature.PHOTOS -> it.copy(allowRemotePhotos = true)
                }
            }
        } else grants[f] = System.currentTimeMillis() + 15 * 60_000
        Notifications.cancel(context, Alerts.ID_CONSENT)
    }

    /**
     * True if [f] is allowed. Otherwise posts the "Allow X to …?" notification here and tells the
     * other device it's waiting (RemoteState with active=false). Use for every remote feature.
     */
    fun checkConsent(f: RemoteFeature, peer: String): Boolean {
        if (isAllowed(f)) return true
        Alerts.consent(context, peer, f)
        send(Packet.RemoteState(f, false, "Waiting for permission. Tap Allow on ${app.prefs.deviceName.value}, then try again."))
        return false
    }

    private fun needAdb(f: RemoteFeature): Boolean {
        if (app.adb.selfConnected) return true
        app.adb.autoConnect()
        send(
            Packet.RemoteState(
                f, false,
                if (app.adb.selfSupported) "ADB isn't connected on ${app.prefs.deviceName.value}. Open Konnect → Remote there and set it up."
                else "${app.prefs.deviceName.value} can't use in-app ADB (needs Android 11+ Wireless debugging; not available for apps on ChromeOS).",
            )
        )
        return false
    }

    private fun send(p: Packet) = app.connection.sendPacket(p)

    // ------------------------------------------------------------------ shell

    fun onShell(req: Packet.ShellRequest, peer: String) {
        if (!checkConsent(RemoteFeature.SHELL, peer)) {
            send(Packet.ShellResponse(req.id, "Permission needed on ${app.prefs.deviceName.value}. Tap Allow there and run it again.", -1))
            return
        }
        if (!app.adb.selfConnected) {
            needAdb(RemoteFeature.SHELL)
            send(Packet.ShellResponse(req.id, "ADB isn't connected on ${app.prefs.deviceName.value}.", -1))
            return
        }
        scope.launch {
            val r = runCatching { app.adb.self.shell(req.command, 60_000) }
                .getOrElse { com.konnect.app.adb.ShellResult(it.message ?: "Failed", -1) }
            send(Packet.ShellResponse(req.id, r.output.take(200_000), r.exitCode))
        }
    }

    // ------------------------------------------------------------------ screen

    fun onScreenStart(req: Packet.ScreenStart, peer: String) {
        if (!checkConsent(RemoteFeature.SCREEN, peer) || !needAdb(RemoteFeature.SCREEN)) return
        screenJob?.cancel()
        sharingNotification(peer, "screen")
        send(Packet.RemoteState(RemoteFeature.SCREEN, true))
        screenJob = scope.launch {
            val maxW = req.maxWidth.coerceIn(320, 1440)
            var failures = 0
            while (isActive && app.connection.isConnected) {
                val ok = runCatching {
                    val png = app.adb.self.exec("screencap -p")
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
                    if (bounds.outWidth <= 0) error("screencap returned no image")
                    screenW = bounds.outWidth
                    screenH = bounds.outHeight
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= maxW) sample *= 2
                    val decoded = BitmapFactory.decodeByteArray(png, 0, png.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    val scaled = if (decoded.width > maxW) {
                        Bitmap.createScaledBitmap(decoded, maxW, (decoded.height * maxW.toFloat() / decoded.width).roundToInt(), true)
                    } else decoded
                    val jpeg = ByteArrayOutputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 60, it); it.toByteArray() }
                    while (!app.connection.sendLossy(Packet.ScreenFrame(jpeg.b64(), screenW, screenH))) delay(40)
                }.isSuccess
                if (ok) failures = 0 else if (++failures >= 5) {
                    send(Packet.RemoteState(RemoteFeature.SCREEN, false, "Screen capture stopped on ${app.prefs.deviceName.value}"))
                    break
                }
            }
            Notifications.cancel(context, ID_SHARING_SCREEN)
        }
    }

    fun onScreenStop() {
        screenJob?.cancel()
        screenJob = null
        Notifications.cancel(context, ID_SHARING_SCREEN)
    }

    fun onScreenInput(i: Packet.ScreenInput) {
        if (screenJob?.isActive != true || !app.adb.selfConnected) return
        val w = screenW.takeIf { it > 0 } ?: return
        val h = screenH
        fun px(v: Float, max: Int) = (v.coerceIn(0f, 1f) * (max - 1)).roundToInt()
        val cmd = when (i.type) {
            ScreenInputType.TAP -> "input tap ${px(i.x, w)} ${px(i.y, h)}"
            ScreenInputType.LONG_PRESS -> "input swipe ${px(i.x, w)} ${px(i.y, h)} ${px(i.x, w)} ${px(i.y, h)} 700"
            ScreenInputType.SWIPE ->
                "input swipe ${px(i.x, w)} ${px(i.y, h)} ${px(i.x2, w)} ${px(i.y2, h)} ${i.durationMs.coerceIn(50, 2000)}"
            ScreenInputType.KEY -> if (i.key.matches(Regex("[A-Z0-9_]{1,40}"))) "input keyevent KEYCODE_${i.key}" else return
            ScreenInputType.TEXT -> "input text ${AdbClient.quote(i.text.take(500).replace(" ", "%s"))}"
        }
        scope.launch { runCatching { app.adb.self.shell(cmd) } }
    }

    // ------------------------------------------------------------------ camera

    fun onCameraStart(req: Packet.CameraStart, peer: String) {
        if (!checkConsent(RemoteFeature.CAMERA, peer)) return
        if (CameraBridge.active) {
            CameraBridge.command(CameraBridge.Command.Switch(req.front))
            return
        }
        val intent = Intent(context, RemoteCameraActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RemoteCameraActivity.EXTRA_FRONT, req.front)
            .putExtra(RemoteCameraActivity.EXTRA_PEER, peer)
        when {
            app.isInForeground || Settings.canDrawOverlays(context) -> context.startActivity(intent)
            app.adb.selfConnected -> scope.launch {
                // The shell may start activities even while Konnect is in the background.
                val component = "${context.packageName}/${RemoteCameraActivity::class.java.name}"
                val r = runCatching {
                    app.adb.self.shell("am start -n $component --ez ${RemoteCameraActivity.EXTRA_FRONT} ${req.front} --es ${RemoteCameraActivity.EXTRA_PEER} ${AdbClient.quote(peer)}")
                }.getOrNull()
                if (r?.ok != true) {
                    Alerts.cameraTapToStart(context, peer, intent)
                    send(Packet.RemoteState(RemoteFeature.CAMERA, false, "Tap the notification on ${app.prefs.deviceName.value} to start the camera."))
                }
            }
            else -> {
                Alerts.cameraTapToStart(context, peer, intent)
                send(Packet.RemoteState(RemoteFeature.CAMERA, false, "Tap the notification on ${app.prefs.deviceName.value} to start the camera."))
            }
        }
    }

    fun onCameraStop() = CameraBridge.command(CameraBridge.Command.Stop)
    fun onTakePhoto() = CameraBridge.command(CameraBridge.Command.TakePhoto)

    /** Called when the link drops: stop everything that was shared. */
    fun stopAll() {
        if (screenJob?.isActive == true) {
            send(Packet.RemoteState(RemoteFeature.SCREEN, false, "${app.prefs.deviceName.value} stopped sharing its screen"))
        }
        onScreenStop()
        if (CameraBridge.active) onCameraStop()
    }

    private fun sharingNotification(peer: String, what: String) {
        val stop = PendingIntent.getBroadcast(
            context, 60, Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_STOP_SHARING),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("Sharing your $what with $peer")
            .setContentText("$peer can see and control this $what.")
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "Stop sharing", stop)
            .build()
        Notifications.notify(context, ID_SHARING_SCREEN, n)
    }

    companion object {
        const val ID_SHARING_SCREEN = 25
    }
}

/** Connects [RemoteHost] with the on-screen [RemoteCameraActivity]. */
object CameraBridge {
    sealed interface Command {
        data object Stop : Command
        data object TakePhoto : Command
        data class Switch(val front: Boolean) : Command
    }

    @Volatile var active = false
    private val _commands = MutableSharedFlow<Command>(extraBufferCapacity = 8)
    val commands: SharedFlow<Command> = _commands.asSharedFlow()
    fun command(c: Command) {
        _commands.tryEmit(c)
    }
}
