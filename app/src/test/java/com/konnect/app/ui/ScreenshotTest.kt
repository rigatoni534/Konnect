package com.konnect.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.KonnectApp
import com.konnect.app.core.Capabilities
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.theme.KonnectTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real screens with Robolectric so we can see them without a device.
 * Output: app/build/outputs/roborazzi/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Suppress("UNCHECKED_CAST")
    private fun <T> flow(name: String): MutableStateFlow<T> {
        val f = KonnectApp.instance.connection.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(KonnectApp.instance.connection) as MutableStateFlow<T>
    }

    private fun connect() {
        flow<LinkState>("_state").value =
            LinkState.Connected("cb-1", "Javi's Chromebook", DeviceKind.CHROMEBOOK, TransportKind.WIFI)
        flow<DeviceStatus?>("_remoteStatus").value = DeviceStatus(
            name = "Javi's Chromebook", kind = DeviceKind.CHROMEBOOK, batteryPercent = 76, charging = true,
            wifiOn = true, bluetoothOn = true, network = "Wi-Fi", dndOn = false, mediaVolume = 0.4f,
            caps = Capabilities(torch = false, ringer = false, directWifi = false, dnd = true),
        )
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun pairing() {
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("01_pairing")
    }

    @Test
    fun connected() {
        connect()
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("02_connected")
    }

    @Test
    fun pairingCode() {
        flow<LinkState>("_state").value = LinkState.Pairing("Pixel 9", DeviceKind.PHONE, "482913", false)
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("03_pairing_code")
    }

    @Test
    @Config(qualifiers = "w1100dp-h760dp-mdpi")
    fun chromebookWindow() {
        connect()
        flow<List<MirroredNotification>>("_remoteNotifications").value = listOf(
            MirroredNotification("k1", "com.example.chat", "Messages", "Mom", "Dinner at 7?", 0),
        )
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("04_chromebook_wide")
    }

    private fun connectPhoneWithAdb() {
        flow<LinkState>("_state").value =
            LinkState.Connected("ph-1", "Pixel 9", DeviceKind.PHONE, TransportKind.WIFI)
        flow<DeviceStatus?>("_remoteStatus").value = DeviceStatus(
            name = "Pixel 9", kind = DeviceKind.PHONE, batteryPercent = 54, charging = false,
            wifiOn = true, bluetoothOn = true, network = "Wi-Fi", dndOn = false, mediaVolume = 0.6f,
            mobileDataOn = true, airplaneOn = false, locationOn = true, brightness = 0.7f, adbConnected = true,
            caps = Capabilities(
                torch = true, ringer = true, directWifi = true, directBluetooth = true, dnd = true,
                telephony = true, camera = true, adbSupported = true,
            ),
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h1700dp-xxhdpi")
    fun adbControls() {
        connectPhoneWithAdb()
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("05_adb_controls")
    }

    @Test
    fun remoteTab() {
        connectPhoneWithAdb()
        MainActivity.navRequests.value = "remote"
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("06_remote")
    }

    @Test
    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    fun settings() {
        MainActivity.navRequests.value = "settings"
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("07_settings")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun devicesConnectedDark() {
        connectPhoneWithAdb()
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("20_devices_connected_dark")
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun devicesConnectedPhoneLight() {
        connectPhoneWithAdb()
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("21_devices_connected_light")
    }

    @Test
    @Config(qualifiers = "w1100dp-h900dp-mdpi")
    fun devicesWideChromebook() {
        connectPhoneWithAdb()
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("22_devices_wide")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun devicesDiscoveryDark() {
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("23_devices_discovery_dark")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun pairingDialogDark() {
        flow<LinkState>("_state").value = LinkState.Pairing("Pixel 9", DeviceKind.PHONE, "482913", true)
        compose.setContent { KonnectTheme { KonnectRoot() } }
        shoot("24_pairing_dialog_dark")
    }
}
