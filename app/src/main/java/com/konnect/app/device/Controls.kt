package com.konnect.app.device

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.core.Action
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.service.Notifications
import kotlin.math.roundToInt

data class ControlResult(val ok: Boolean, val message: String)

/** Executes quick-control [Action]s on this device (requested locally or by the paired device). */
class Controls(private val context: Context, private val monitor: DeviceMonitor) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val nm = context.getSystemService(NotificationManager::class.java)

    fun execute(action: Action, value: Float?): ControlResult {
        val result = runCatching { run(action, value) }
            .getOrElse { ControlResult(false, it.message ?: it.javaClass.simpleName) }
        monitor.refresh()
        return result
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun run(action: Action, value: Float?): ControlResult = when (action) {
        Action.WIFI_SET -> {
            val on = (value ?: 0f) > 0.5f
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            // setWifiEnabled only works for apps targeting Android 9 or lower (the "direct" build);
            // with in-app ADB the shell can do it on any build.
            val changed = runCatching { wifi.setWifiEnabled(on) }.getOrDefault(false) ||
                adb("cmd wifi set-wifi-enabled ${if (on) "enabled" else "disabled"}", "svc wifi ${if (on) "enable" else "disable"}")
            if (changed) ControlResult(true, "Wi-Fi turned ${if (on) "on" else "off"}")
            else openPanel(panelIntent(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS), "Wi-Fi")
        }

        Action.BLUETOOTH_SET -> {
            val on = (value ?: 0f) > 0.5f
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: return ControlResult(false, "No Bluetooth on this device")
            // enable()/disable() only work for apps targeting Android 12L or lower; ADB works everywhere.
            val changed = runCatching { if (on) adapter.enable() else adapter.disable() }.getOrDefault(false) ||
                adb("cmd bluetooth_manager ${if (on) "enable" else "disable"}", "svc bluetooth ${if (on) "enable" else "disable"}")
            if (changed) ControlResult(true, "Bluetooth turning ${if (on) "on" else "off"}")
            else openPanel(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth")
        }

        Action.OPEN_INTERNET_PANEL ->
            openPanel(panelIntent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIRELESS_SETTINGS), "Internet")

        Action.DND_SET -> {
            val on = (value ?: 0f) > 0.5f
            val filter = if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
            when {
                nm.isNotificationPolicyAccessGranted -> {
                    nm.setInterruptionFilter(filter)
                    ControlResult(true, "Do Not Disturb ${if (on) "on" else "off"}")
                }
                NotificationMirrorService.requestInterruptionFilter(filter) ->
                    ControlResult(true, "Do Not Disturb ${if (on) "on" else "off"}")
                else -> ControlResult(false, "Konnect needs notification access to change Do Not Disturb")
            }
        }

        Action.TORCH_SET -> {
            val id = monitor.torchCameraId ?: return ControlResult(false, "No flashlight on this device")
            val on = (value ?: 0f) > 0.5f
            context.getSystemService(CameraManager::class.java).setTorchMode(id, on)
            ControlResult(true, "Flashlight ${if (on) "on" else "off"}")
        }

        Action.RINGER_CYCLE -> {
            val next = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE ->
                    if (nm.isNotificationPolicyAccessGranted) AudioManager.RINGER_MODE_SILENT
                    else AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            audio.ringerMode = next
            ControlResult(
                true,
                when (next) {
                    AudioManager.RINGER_MODE_VIBRATE -> "Ringer: vibrate"
                    AudioManager.RINGER_MODE_SILENT -> "Ringer: silent"
                    else -> "Ringer: sound on"
                },
            )
        }

        Action.MEDIA_VOLUME_SET -> {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val v = ((value ?: 0.5f).coerceIn(0f, 1f) * max).roundToInt()
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
            ControlResult(true, "Volume ${(v * 100f / max.coerceAtLeast(1)).roundToInt()}%")
        }

        // The active media session handles these when there is one; otherwise send media keys.
        Action.MEDIA_PLAY_PAUSE -> KonnectApp.instance.nowPlayingHost.control(action, value)
            ?: mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Play/pause")
        Action.MEDIA_NEXT -> KonnectApp.instance.nowPlayingHost.control(action, value)
            ?: mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next track")
        Action.MEDIA_PREVIOUS -> KonnectApp.instance.nowPlayingHost.control(action, value)
            ?: mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track")
        Action.MEDIA_SEEK -> KonnectApp.instance.nowPlayingHost.control(action, value)
            ?: ControlResult(false, "Nothing is playing")
        Action.CALL_SILENCE -> KonnectApp.instance.calls.silence()
        Action.CALL_DECLINE -> KonnectApp.instance.calls.decline()

        Action.FIND_DEVICE -> {
            FindMyDevice.start(context)
            ControlResult(true, "Ringing")
        }

        Action.MOBILE_DATA_SET -> onOff(value, "Mobile data") { "svc data ${if (it) "enable" else "disable"}" }
        Action.AIRPLANE_SET -> onOff(value, "Airplane mode") { "cmd connectivity airplane-mode ${if (it) "enable" else "disable"}" }
        Action.LOCATION_SET -> onOff(value, "Location") { "cmd location set-location-enabled $it" }
        Action.LOCK_SCREEN -> needAdb("Screen locked") { "input keyevent KEYCODE_SLEEP" }
        Action.WAKE_SCREEN -> needAdb("Screen on") { "input keyevent KEYCODE_WAKEUP" }
        Action.BRIGHTNESS_SET -> {
            val level = ((value ?: 0.5f).coerceIn(0f, 1f) * 255).roundToInt().coerceAtLeast(1)
            needAdb("Brightness ${(level * 100 / 255)}%") {
                "settings put system screen_brightness_mode 0; settings put system screen_brightness $level"
            }
        }

        Action.STOP_FIND_DEVICE -> {
            FindMyDevice.stop(context)
            ControlResult(true, "Stopped ringing")
        }
    }

    private fun panelIntent(panel: String, fallback: String) =
        Intent(if (Build.VERSION.SDK_INT >= 29) panel else fallback)

    /** Runs the first ADB command that succeeds. False when ADB isn't connected or all fail. */
    private fun adb(vararg commands: String): Boolean {
        val adb = KonnectApp.instance.adb
        if (!adb.selfConnected) return false
        return commands.any { cmd -> runCatching { adb.shellBlocking(cmd).ok }.getOrDefault(false) }
    }

    private fun needAdb(success: String, command: () -> String): ControlResult {
        val adb = KonnectApp.instance.adb
        if (!adb.selfConnected) {
            return ControlResult(false, "This needs ADB on ${KonnectApp.instance.prefs.deviceName.value}. Set it up in Konnect → Remote.")
        }
        val r = adb.shellBlocking(command())
        return if (r.ok) ControlResult(true, success) else ControlResult(false, r.output.ifBlank { "Command failed" })
    }

    private fun onOff(value: Float?, label: String, command: (Boolean) -> String): ControlResult {
        val on = (value ?: 0f) > 0.5f
        return needAdb("$label ${if (on) "on" else "off"}") { command(on) }
    }

    private fun mediaKey(code: Int, label: String): ControlResult {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        return ControlResult(true, label)
    }

    /**
     * Modern Android doesn't let apps flip Wi-Fi/Bluetooth, so we show the system panel instead.
     * Starting an activity from the background is only allowed when Konnect is visible or has
     * "Display over other apps"; otherwise we post a notification the user can tap.
     */
    private fun openPanel(intent: Intent, label: String): ControlResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val app = KonnectApp.instance
        if (app.isInForeground || Settings.canDrawOverlays(context)) {
            val started = runCatching { context.startActivity(intent) }.isSuccess
            if (started) return ControlResult(true, "Opened $label controls on ${app.prefs.deviceName.value}")
        }
        val pi = PendingIntent.getActivity(
            context, label.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("Change $label")
            .setContentText("Your other device asked to change $label. Tap to open the controls.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        Notifications.notify(context, Notifications.ID_PANEL_PROMPT, n)
        return ControlResult(true, "Sent a $label prompt to ${app.prefs.deviceName.value}")
    }
}
