package com.konnect.app.device

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.konnect.app.KonnectApp
import com.konnect.app.core.Capabilities
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.Prefs
import com.konnect.app.service.NotificationMirrorService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Watches this device's battery, radios, sound and flashlight and exposes a [DeviceStatus]. */
class DeviceMonitor(private val context: Context, private val prefs: Prefs) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val camera = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    val torchCameraId: String? = runCatching {
        camera?.cameraIdList?.firstOrNull {
            camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    @Volatile var torchOn = false
        private set

    private val _status = MutableStateFlow(DeviceStatus())
    val status: StateFlow<DeviceStatus> = _status.asStateFlow()

    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = refresh()
    }

    private val volumeObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                torchOn = enabled
                refresh()
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            main.postDelayed(this, 15_000)
        }
    }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor("mobile_data"), false, volumeObserver)
        runCatching { cm.registerDefaultNetworkCallback(networkCallback) }
        runCatching { camera?.registerTorchCallback(torchCallback, main) }
        main.post(ticker)
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { context.unregisterReceiver(receiver) }
        context.contentResolver.unregisterContentObserver(volumeObserver)
        runCatching { cm.unregisterNetworkCallback(networkCallback) }
        runCatching { camera?.unregisterTorchCallback(torchCallback) }
        main.removeCallbacks(ticker)
    }

    fun refresh() {
        _status.value = snapshot()
    }

    private fun snapshot(): DeviceStatus {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val batteryStatus = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }?.div(10f)

        val bt = context.getSystemService(BluetoothManager::class.java)?.adapter
        val btOn = runCatching { bt?.isEnabled == true }.getOrDefault(false)

        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol

        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val network = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }

        val target = context.applicationInfo.targetSdkVersion
        val pm = context.packageManager
        val cr = context.contentResolver
        val adb = KonnectApp.instance.adb
        val brightness = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) / 255f }
            .getOrDefault(-1f).coerceAtMost(1f)
        val location = runCatching { context.getSystemService(LocationManager::class.java).isLocationEnabled }.getOrDefault(false)
        return DeviceStatus(
            name = prefs.deviceName.value,
            kind = prefs.kind,
            batteryPercent = if (level >= 0) level * 100 / scale else -1,
            charging = plugged || batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
                batteryStatus == BatteryManager.BATTERY_STATUS_FULL,
            batteryTempC = temp,
            wifiOn = wifi?.isWifiEnabled == true,
            bluetoothOn = btOn,
            network = network,
            dndOn = nm.currentInterruptionFilter.let {
                it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            },
            ringerMode = audio.ringerMode,
            mediaVolume = vol,
            torchOn = torchOn,
            mobileDataOn = Settings.Global.getInt(cr, "mobile_data", 0) == 1,
            airplaneOn = Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            locationOn = location,
            brightness = brightness,
            adbConnected = adb.selfConnected,
            caps = Capabilities(
                torch = torchCameraId != null,
                ringer = prefs.kind != DeviceKind.CHROMEBOOK && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
                directWifi = target < 29 || adb.selfConnected,
                directBluetooth = (target < 33 || adb.selfConnected) && bt != null,
                dnd = nm.isNotificationPolicyAccessGranted || NotificationMirrorService.isConnected,
                notificationMirror = NotificationMirrorService.isEnabled(context),
                telephony = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
                camera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY),
                adbSupported = adb.selfSupported,
                sms = Permissions.smsGranted(context),
                calls = Permissions.callsGranted(context),
                gallery = Permissions.photosGranted(context),
                mediaSessions = NotificationMirrorService.isEnabled(context),
            ),
        )
    }
}
