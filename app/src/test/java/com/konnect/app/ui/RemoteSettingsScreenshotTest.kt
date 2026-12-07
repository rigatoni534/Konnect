package com.konnect.app.ui

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.KonnectApp
import com.konnect.app.core.Capabilities
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.screens.RemoteScreen
import com.konnect.app.ui.screens.SettingsScreen
import com.konnect.app.ui.theme.KonnectTheme
import com.konnect.app.ui.widget.WidgetConfig
import com.konnect.app.ui.widget.WidgetConfigScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Remote tab, Settings and the widget settings screen, phone/wide/dark. Output: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class RemoteSettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Suppress("UNCHECKED_CAST")
    private fun <T> flow(name: String): MutableStateFlow<T> {
        val f = KonnectApp.instance.connection.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(KonnectApp.instance.connection) as MutableStateFlow<T>
    }

    @Before
    fun connect() {
        flow<LinkState>("_state").value = LinkState.Connected("ph-1", "Pixel 9", DeviceKind.PHONE, TransportKind.WIFI)
        flow<DeviceStatus?>("_remoteStatus").value = DeviceStatus(
            name = "Pixel 9", kind = DeviceKind.PHONE, batteryPercent = 54, charging = false,
            wifiOn = true, bluetoothOn = true, network = "Wi-Fi", dndOn = false, adbConnected = true,
            caps = Capabilities(torch = true, ringer = true, dnd = true, telephony = true, camera = true, adbSupported = true),
        )
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun remoteHome() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        shoot("rs_01_remote_phone")
    }

    @Test
    @Config(qualifiers = "w1100dp-h760dp-mdpi")
    fun remoteHomeWide() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        shoot("rs_02_remote_wide")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun remoteHomeDark() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        shoot("rs_03_remote_dark")
    }

    @Test
    fun terminal() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Terminal.", substring = true)).performClick()
        shoot("rs_04_terminal")
    }

    @Test
    fun screenViewer() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Screen.", substring = true)).performClick()
        shoot("rs_05_screen_viewer")
    }

    @Test
    fun cameraViewer() {
        compose.setContent { KonnectTheme { RemoteScreen() } }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Camera.", substring = true)).performClick()
        shoot("rs_06_camera_viewer")
    }

    @Test
    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    fun settingsLight() {
        compose.setContent { KonnectTheme { SettingsScreen() } }
        shoot("rs_07_settings_light")
    }

    @Test
    @Config(qualifiers = "w411dp-h2600dp-night-xxhdpi")
    fun settingsDark() {
        compose.setContent { KonnectTheme { SettingsScreen() } }
        shoot("rs_08_settings_dark")
    }

    @Test
    @Config(qualifiers = "w1100dp-h1000dp-mdpi")
    fun settingsWide() {
        compose.setContent { KonnectTheme { SettingsScreen() } }
        shoot("rs_09_settings_wide")
    }

    @Test
    @Config(qualifiers = "w411dp-h1900dp-night-xxhdpi")
    fun widgetConfigDark() {
        compose.setContent { KonnectTheme { WidgetConfigScreen(load = { WidgetConfig() }, save = {}, close = {}) } }
        shoot("rs_10_widget_config_dark")
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp-mdpi")
    fun widgetConfigWide() {
        compose.setContent { KonnectTheme { WidgetConfigScreen(load = { WidgetConfig() }, save = {}, close = {}) } }
        shoot("rs_11_widget_config_wide")
    }
}
