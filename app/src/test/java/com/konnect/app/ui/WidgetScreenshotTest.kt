package com.konnect.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.konnect.app.KonnectApp
import com.konnect.app.core.Capabilities
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.theme.KonnectTheme
import com.konnect.app.ui.widget.KonnectWidget
import com.konnect.app.ui.widget.WidgetConfig
import com.konnect.app.ui.widget.WidgetConfigScreen
import com.konnect.app.ui.widget.WidgetDevice
import com.konnect.app.ui.widget.WidgetStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the home-screen widget at several sizes (as real RemoteViews) plus the V3 screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetScreenshotTest {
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
            name = "Pixel 9", kind = DeviceKind.PHONE, batteryPercent = 68, charging = false, batteryTempC = 31f,
            wifiOn = true, bluetoothOn = false, network = "Wi-Fi · Home", dndOn = true, torchOn = false,
            caps = Capabilities(torch = true, ringer = true, dnd = true, telephony = true, camera = true),
        )
    }

    private fun renderWidget(name: String, w: Int, h: Int, config: WidgetConfig = WidgetConfig()) {
        val context = ApplicationProvider.getApplicationContext<KonnectApp>()
        val state = mutablePreferencesOf().also { config.writeTo(it) }
        val rv = runBlocking { KonnectWidget().compose(context, size = DpSize(w.dp, h.dp), state = state) }
        val density = context.resources.displayMetrics.density
        val wp = (w * density).toInt()
        val hp = (h * density).toInt()
        val parent = FrameLayout(context)
        val view = rv.apply(context, parent)
        parent.addView(view, FrameLayout.LayoutParams(wp, hp))
        parent.measure(View.MeasureSpec.makeMeasureSpec(wp, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hp, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, wp, hp)
        val pad = (16 * density).toInt()
        val bmp = Bitmap.createBitmap(wp + 2 * pad, hp + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF8E9AAF.toInt()) // wallpaper-ish backdrop
        c.translate(pad.toFloat(), pad.toFloat())
        parent.draw(c)
        val out = File("build/outputs/roborazzi/widget_$name.png").apply { parentFile?.mkdirs() }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun widget1x1() = renderWidget("1x1", 64, 64)
    @Test fun widget2x1() = renderWidget("2x1", 140, 64)
    @Test fun widget4x1() = renderWidget("4x1", 320, 70)
    @Test fun widget2x2() = renderWidget("2x2", 150, 150)
    @Test fun widget4x2() = renderWidget("4x2", 320, 150)
    @Test fun widget4x3() = renderWidget("4x3", 320, 230)
    @Test fun widget4x3VibrantBoth() = renderWidget(
        "4x3_vibrant_both", 320, 230,
        WidgetConfig(device = WidgetDevice.BOTH, style = WidgetStyle.VIBRANT, showTemperature = true),
    )

    private fun playOnOtherDevice(withArt: Boolean) {
        val viewer = KonnectApp.instance.nowPlaying
        val f = viewer.javaClass.getDeclaredField("_media").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (f.get(viewer) as MutableStateFlow<com.konnect.app.core.MediaInfo?>).value = com.konnect.app.core.MediaInfo(
            title = "Blinding Lights", artist = "The Weeknd", app = "Spotify", durationMs = 200_000, positionMs = 83_000,
            playing = true, artKey = "k",
        )
        if (withArt) {
            val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFFE91E63.toInt()) }
            val m = viewer.javaClass.getDeclaredMethod("setArt", Bitmap::class.java).apply { isAccessible = true }
            m.invoke(viewer, bmp)
        }
    }

    @Test fun widget4x3Media() {
        playOnOtherDevice(withArt = true)
        renderWidget("4x3_media", 320, 230)
    }

    @Test fun widget4x3MediaNoArt() {
        playOnOtherDevice(withArt = false)
        renderWidget("4x3_media_noart", 320, 230, WidgetConfig(style = WidgetStyle.VIBRANT))
    }

    @Test fun widget4x4Media() {
        playOnOtherDevice(withArt = true)
        renderWidget("4x4_media", 320, 300)
    }

    @Test fun widget4x3MediaOff() {
        playOnOtherDevice(withArt = true)
        renderWidget("4x3_media_off", 320, 230, WidgetConfig(showMedia = false))
    }

    @Test
    @Config(qualifiers = "w411dp-h1900dp-xxhdpi")
    fun widgetSettings() {
        compose.setContent { KonnectTheme { WidgetConfigScreen(load = { WidgetConfig() }, save = {}, close = {}) } }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/08_widget_settings.png")
    }

    @Test
    fun notifications() {
        flow<List<MirroredNotification>>("_remoteNotifications").value = listOf(
            MirroredNotification("k1", "com.example.chat", "Messages", "Mom", "Dinner at 7?", 0),
            MirroredNotification("k2", "com.example.mail", "Gmail", "Ms. Rivera", "Field trip forms are due Friday", 0),
            MirroredNotification("k3", "com.example.cal", "Calendar", "Robotics club", "Starts in 15 minutes · Room 204", 0),
        )
        MainActivity.navRequests.value = "notifications"
        compose.setContent { KonnectTheme { KonnectRoot() } }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/09_notifications.png")
    }
}
