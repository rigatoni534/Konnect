package com.konnect.app.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.UUID

@Serializable
data class PairedDevice(
    val deviceId: String,
    val name: String,
    val kind: DeviceKind,
    val key: String, // base64 long-term key
    val lastHost: String? = null,
    val lastPort: Int? = null,
    val lastBluetoothAddress: String? = null,
)

@Serializable
data class SyncSettings(
    val clipboard: Boolean = true,
    /** Send automatically whenever Konnect is opened/focused and the clipboard changed. */
    val clipboardAutoSend: Boolean = true,
    val notifications: Boolean = true,
    val allowRemoteControl: Boolean = true,
    val wifiTransport: Boolean = true,
    val bluetoothTransport: Boolean = true,
    // Remote features: what the *other* device may do to this one. Off until you allow them
    // (Konnect asks with a notification the first time).
    val allowRemoteShell: Boolean = false,
    val allowRemoteScreen: Boolean = false,
    val allowRemoteCamera: Boolean = false,
    val allowRemoteMessages: Boolean = false,
    val allowRemotePhotos: Boolean = false,
    // Konnect 4.0
    /** Tell the other device about incoming calls (phone only). */
    val shareCalls: Boolean = true,
    /** Accept files sent from the other device. */
    val receiveFiles: Boolean = true,
    /** Share what's playing on this device, and show what's playing on the other one. */
    val nowPlaying: Boolean = true,
    // Device watch alerts about the other device.
    val watchLowBattery: Boolean = true,
    val watchCharged: Boolean = true,
    val watchLeftBehind: Boolean = true,
    // Updates
    val autoUpdateCheck: Boolean = true,
    val includePrereleases: Boolean = false,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("konnect", Context.MODE_PRIVATE)

    val deviceId: String = sp.getString("device_id", null) ?: UUID.randomUUID().toString().also {
        sp.edit().putString("device_id", it).apply()
    }

    val kind: DeviceKind = detectKind(context)

    private val _deviceName = MutableStateFlow(sp.getString("device_name", null) ?: defaultName(context))
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()

    private val _paired = MutableStateFlow(loadPaired())
    val paired: StateFlow<List<PairedDevice>> = _paired.asStateFlow()

    private val _settings = MutableStateFlow(
        sp.getString("settings", null)?.let {
            runCatching { KonnectJson.decodeFromString(SyncSettings.serializer(), it) }.getOrNull()
        } ?: SyncSettings()
    )
    val settings: StateFlow<SyncSettings> = _settings.asStateFlow()

    fun identity() = SelfIdentity(deviceId, deviceName.value, kind)

    var adbPaired: Boolean
        get() = sp.getBoolean("adb_paired", false)
        set(v) = sp.edit().putBoolean("adb_paired", v).apply()

    /** Id of the newest release asset already checked by the updater. */
    var lastSeenUpdateAsset: Long
        get() = sp.getLong("update_asset", 0)
        set(v) = sp.edit().putLong("update_asset", v).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("update_checked", 0)
        set(v) = sp.edit().putLong("update_checked", v).apply()

    fun setDeviceName(name: String) {
        _deviceName.value = name
        sp.edit().putString("device_name", name).apply()
    }

    fun updateSettings(block: (SyncSettings) -> SyncSettings) {
        val s = block(_settings.value)
        _settings.value = s
        sp.edit().putString("settings", KonnectJson.encodeToString(SyncSettings.serializer(), s)).apply()
    }

    fun keyFor(deviceId: String): ByteArray? = _paired.value.firstOrNull { it.deviceId == deviceId }?.key?.unb64()

    @Synchronized
    fun upsertPaired(device: PairedDevice) {
        val list = _paired.value.filterNot { it.deviceId == device.deviceId } + device
        savePaired(list)
    }

    @Synchronized
    fun updatePaired(deviceId: String, block: (PairedDevice) -> PairedDevice) {
        savePaired(_paired.value.map { if (it.deviceId == deviceId) block(it) else it })
    }

    @Synchronized
    fun forget(deviceId: String) = savePaired(_paired.value.filterNot { it.deviceId == deviceId })

    private fun savePaired(list: List<PairedDevice>) {
        _paired.value = list
        sp.edit().putString("paired", KonnectJson.encodeToString(ListSerializer(PairedDevice.serializer()), list)).apply()
    }

    private fun loadPaired(): List<PairedDevice> = sp.getString("paired", null)?.let {
        runCatching { KonnectJson.decodeFromString(ListSerializer(PairedDevice.serializer()), it) }.getOrNull()
    } ?: emptyList()

    companion object {
        fun detectKind(context: Context): DeviceKind {
            val pm = context.packageManager
            return when {
                pm.hasSystemFeature("org.chromium.arc") ||
                    pm.hasSystemFeature("org.chromium.arc.device_management") -> DeviceKind.CHROMEBOOK
                context.resources.configuration.smallestScreenWidthDp >= 600 &&
                    !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) -> DeviceKind.TABLET
                else -> DeviceKind.PHONE
            }
        }

        private fun defaultName(context: Context): String {
            val global = runCatching {
                Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()
            return when {
                !global.isNullOrBlank() -> global
                detectKind(context) == DeviceKind.CHROMEBOOK -> "Chromebook"
                else -> Build.MODEL
            }
        }
    }
}
