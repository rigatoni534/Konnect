package com.konnect.app.ui.widget

import androidx.annotation.DrawableRes
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.konnect.app.R
import com.konnect.app.core.Action
import com.konnect.app.core.DeviceStatus

/** Whose information the widget shows. Controls act on the device shown (the other one for BOTH). */
enum class WidgetDevice(val label: String) { OTHER("Other device"), THIS("This device"), BOTH("Both") }

/** Widget background. */
enum class WidgetStyle(val label: String) { TINTED("Tinted"), VIBRANT("Vibrant"), SUBTLE("See-through") }

/** One-tap buttons the widget can show, in the order the user picked them. */
enum class WidgetControl(val label: String, @param:DrawableRes val icon: Int) {
    CLIPBOARD("Send clipboard", R.drawable.ic_tile_clipboard),
    FIND("Find device", R.drawable.ic_w_find),
    WIFI("Wi-Fi", R.drawable.ic_w_wifi),
    BLUETOOTH("Bluetooth", R.drawable.ic_w_bluetooth),
    DND("Do Not Disturb", R.drawable.ic_w_dnd),
    TORCH("Flashlight", R.drawable.ic_w_torch),
    RINGER("Ringer mode", R.drawable.ic_w_ringer),
    PLAY_PAUSE("Play / pause", R.drawable.ic_w_play_pause),
    NEXT("Next track", R.drawable.ic_w_next),
    MOBILE_DATA("Mobile data", R.drawable.ic_w_data),
    LOCK("Lock screen", R.drawable.ic_w_lock);

    /** Whether the control is "on" right now (drawn filled), or null for plain buttons. */
    fun isOn(s: DeviceStatus?): Boolean? = when (this) {
        WIFI -> s?.wifiOn
        BLUETOOTH -> s?.bluetoothOn
        DND -> s?.dndOn
        TORCH -> s?.torchOn
        MOBILE_DATA -> s?.mobileDataOn
        else -> null
    }

    /** Whether the device can do this at all. */
    fun available(s: DeviceStatus?): Boolean = when (this) {
        TORCH -> s?.caps?.torch != false
        RINGER -> s?.caps?.ringer != false
        MOBILE_DATA -> s?.caps?.telephony != false && s?.adbConnected != false
        LOCK -> s?.adbConnected != false
        else -> true
    }

    /** The command to send, given the current status (toggles flip). Null for CLIPBOARD. */
    fun command(s: DeviceStatus?): Pair<Action, Float?>? = when (this) {
        CLIPBOARD -> null
        FIND -> Action.FIND_DEVICE to null
        WIFI -> Action.WIFI_SET to if (s?.wifiOn == true) 0f else 1f
        BLUETOOTH -> Action.BLUETOOTH_SET to if (s?.bluetoothOn == true) 0f else 1f
        DND -> Action.DND_SET to if (s?.dndOn == true) 0f else 1f
        TORCH -> Action.TORCH_SET to if (s?.torchOn == true) 0f else 1f
        RINGER -> Action.RINGER_CYCLE to null
        PLAY_PAUSE -> Action.MEDIA_PLAY_PAUSE to null
        NEXT -> Action.MEDIA_NEXT to null
        MOBILE_DATA -> Action.MOBILE_DATA_SET to if (s?.mobileDataOn == true) 0f else 1f
        LOCK -> Action.LOCK_SCREEN to null
    }
}

/** Per-widget settings, stored in the widget's own Glance state. */
data class WidgetConfig(
    val device: WidgetDevice = WidgetDevice.OTHER,
    val showName: Boolean = true,
    val showStatus: Boolean = true,
    val showNetwork: Boolean = true,
    val showTemperature: Boolean = false,
    val controls: List<WidgetControl> = DEFAULT_CONTROLS,
    val style: WidgetStyle = WidgetStyle.TINTED,
    /** Show what's playing on the shown device in the bigger layouts. */
    val showMedia: Boolean = true,
) {
    fun writeTo(p: MutablePreferences) {
        p[K_DEVICE] = device.name
        p[K_NAME] = showName
        p[K_STATUS] = showStatus
        p[K_NETWORK] = showNetwork
        p[K_TEMP] = showTemperature
        p[K_CONTROLS] = controls.joinToString(",") { it.name }
        p[K_STYLE] = style.name
        p[K_MEDIA] = showMedia
    }

    companion object {
        val DEFAULT_CONTROLS = listOf(
            WidgetControl.CLIPBOARD, WidgetControl.FIND, WidgetControl.WIFI, WidgetControl.BLUETOOTH,
            WidgetControl.DND, WidgetControl.PLAY_PAUSE, WidgetControl.TORCH, WidgetControl.RINGER,
        )

        private val K_DEVICE = stringPreferencesKey("device")
        private val K_NAME = booleanPreferencesKey("show_name")
        private val K_STATUS = booleanPreferencesKey("show_status")
        private val K_NETWORK = booleanPreferencesKey("show_network")
        private val K_TEMP = booleanPreferencesKey("show_temp")
        private val K_CONTROLS = stringPreferencesKey("controls")
        private val K_STYLE = stringPreferencesKey("style")
        private val K_MEDIA = booleanPreferencesKey("show_media")

        fun from(p: Preferences): WidgetConfig {
            val d = WidgetConfig()
            return WidgetConfig(
                device = p[K_DEVICE]?.let { runCatching { WidgetDevice.valueOf(it) }.getOrNull() } ?: d.device,
                showName = p[K_NAME] ?: d.showName,
                showStatus = p[K_STATUS] ?: d.showStatus,
                showNetwork = p[K_NETWORK] ?: d.showNetwork,
                showTemperature = p[K_TEMP] ?: d.showTemperature,
                controls = p[K_CONTROLS]?.let { s ->
                    s.split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { WidgetControl.valueOf(it) }.getOrNull() }
                } ?: d.controls,
                style = p[K_STYLE]?.let { runCatching { WidgetStyle.valueOf(it) }.getOrNull() } ?: d.style,
                showMedia = p[K_MEDIA] ?: d.showMedia,
            )
        }
    }
}
