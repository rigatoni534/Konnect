package com.konnect.app.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.SquareIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.appWidgetBackground
import android.os.Build
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.clip.SendClipboardActivity
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.MediaInfo
import com.konnect.app.core.LinkState
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.MainActivity
import kotlin.math.roundToInt

/**
 * Home-screen widget. Resizes from a single cell (just the battery ring) up to a panel with a grid
 * of controls; what it shows and which buttons it has are set per widget in [WidgetConfigActivity].
 * Uses GlanceTheme, so it follows the wallpaper's Material You colors.
 */
class KonnectWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(TINY, ROW_SMALL, ROW, SQUARE, PANEL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = runCatching { GlanceAppWidgetManager(context).getAppWidgetId(id) }.getOrDefault(0)
        provideContent {
            val config = WidgetConfig.from(currentState<Preferences>())
            GlanceTheme { Content(config, widgetId) }
        }
    }

    /** Everything the layouts need, resolved once per composition. */
    private class Model(
        val name: String,
        val status: DeviceStatus?,
        val subtitle: String,
        val details: List<String>,
        val connected: Boolean,
        val local: Boolean,
        val second: Pair<String, DeviceStatus>?,
        val media: MediaInfo? = null,
        val art: Bitmap? = null,
    )

    private class Palette(
        val background: ColorProvider,
        val text: ColorProvider,
        val textVariant: ColorProvider,
        val ring: Int,
        val track: Int,
        val ringText: Int,
        val on: ColorProvider,
        val onContent: ColorProvider,
        val off: ColorProvider,
        val offContent: ColorProvider,
        /** Tonal container for the status chip, now-playing line and second device. */
        val chip: ColorProvider,
        val chipText: ColorProvider,
        val ringBg: Int?,
    )

    @Composable
    private fun Content(config: WidgetConfig, widgetId: Int) {
        val app = KonnectApp.instance
        val context = LocalContext.current
        val state by app.connection.state.collectAsState()
        val remote by app.connection.remoteStatus.collectAsState()
        val local by app.monitor.status.collectAsState()
        val selfName by app.prefs.deviceName.collectAsState()
        val link = state as? LinkState.Connected
        val remoteMedia by app.nowPlaying.media.collectAsState()
        val localMedia by app.nowPlayingHost.local.collectAsState()

        val model = if (config.device == WidgetDevice.THIS) {
            Model(
                name = selfName, status = local, subtitle = if (local.charging) "Charging" else "This device",
                details = details(config, local), connected = true, local = true, second = null,
                media = localMedia.takeIf { config.showMedia },
            )
        } else {
            val name = link?.name ?: app.prefs.paired.value.firstOrNull()?.name ?: "Konnect"
            val s = remote.takeIf { link != null }
            Model(
                name = name, status = s,
                subtitle = when {
                    link == null -> "Not connected"
                    s == null -> "Connected"
                    else -> (if (s.charging) "Charging" else "Connected") + " · " +
                        (if (link.transport == TransportKind.WIFI) "Wi-Fi" else "Bluetooth")
                },
                details = if (s != null) details(config, s) else emptyList(),
                connected = link != null, local = false,
                second = if (config.device == WidgetDevice.BOTH) selfName to local else null,
                media = remoteMedia.takeIf { config.showMedia && link != null },
                art = if (config.showMedia && link != null) app.nowPlaying.artBitmap else null,
            )
        }
        val p = palette(context, config.style)
        val size = LocalSize.current
        val settings = actionStartActivity(
            Intent(context, WidgetConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )

        Box(
            GlanceModifier.fillMaxSize().appWidgetBackground().background(p.background).widgetCorners()
                .clickable(actionStartActivity<MainActivity>()),
            contentAlignment = Alignment.Center,
        ) {
            when {
                size.width < ROW_SMALL.width && size.height < SQUARE.height -> Tiny(model, p, size)
                size.height < SQUARE.height -> RowLayout(model, config, p, size)
                size.width < PANEL.width -> SquareLayout(model, config, p, size)
                else -> PanelLayout(model, config, p, size, settings, large = size.height >= LARGE.height)
            }
        }
    }

    // ---------------------------------------------------------------- layouts

    /** 1×1: the ring alone. */
    @Composable
    private fun Tiny(m: Model, p: Palette, size: DpSize) {
        Ring(m.status, p, minOf(size.width, size.height) - 12.dp, withBackground = true)
    }

    /** One row: ring, then text, then as many buttons as fit. */
    @Composable
    private fun RowLayout(m: Model, config: WidgetConfig, p: Palette, size: DpSize) {
        val ringSize = (size.height - 14.dp).coerceIn(34.dp, 64.dp)
        val textWidth = 100.dp
        val button = 44.dp
        val fit = ((size.width - ringSize - textWidth - 24.dp) / (button + 6.dp)).toInt().coerceIn(0, 6)
        val controls = controlsFor(m, config).take(fit)
        Row(GlanceModifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Ring(m.status, p, ringSize)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                if (config.showName) Title(m.name, p, 15.sp)
                if (config.showStatus) Body(m.subtitle, p)
            }
            if (controls.isNotEmpty()) Spacer(GlanceModifier.width(4.dp))
            controls.forEach {
                Spacer(GlanceModifier.width(6.dp))
                ControlButton(it, m, p, button, square = true)
            }
        }
    }

    /** About 2×2: big ring, name, and a few buttons when there's room. */
    @Composable
    private fun SquareLayout(m: Model, config: WidgetConfig, p: Palette, size: DpSize) {
        // ring + name + buttons need about 165dp; the subtitle needs another ~20dp on top.
        val roomForButtons = size.height >= 165.dp
        val roomForSubtitle = if (roomForButtons) size.height >= 190.dp else size.height >= 120.dp
        val ringSize = (size.height * (if (roomForButtons) 0.36f else 0.55f)).coerceIn(44.dp, 96.dp)
        Column(
            GlanceModifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ring(m.status, p, ringSize)
            Spacer(GlanceModifier.height(6.dp))
            if (config.showName) Title(m.name, p, 14.sp)
            if (config.showStatus && roomForSubtitle) Body(m.subtitle, p)
            if (roomForButtons) {
                val controls = controlsFor(m, config).take(((size.width - 12.dp) / 48.dp).toInt().coerceIn(0, 3))
                if (controls.isNotEmpty()) {
                    Spacer(GlanceModifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        controls.forEachIndexed { i, c ->
                            if (i > 0) Spacer(GlanceModifier.width(6.dp))
                            ControlButton(c, m, p, 42.dp, square = false)
                        }
                    }
                }
            }
        }
    }

    /** 3×2 and up: header with details, then rows of buttons; a settings button in the corner. */
    @Composable
    private fun PanelLayout(m: Model, config: WidgetConfig, p: Palette, size: DpSize, settings: Action, large: Boolean) {
        val button = if (large) 52.dp else 46.dp
        val perRow = ((size.width - 32.dp) / (button + 8.dp)).toInt().coerceIn(1, 6)
        val headerHeight = if (large) 74.dp else 54.dp
        val secondHeight = if (large && m.second != null) 34.dp else 0.dp
        // The now-playing line takes a slot from the buttons, and only appears when there's room for it.
        val showMedia = m.media != null && size.height >= 130.dp
        val mediaHeight = if (showMedia) 44.dp else 0.dp
        val rows = ((size.height - headerHeight - secondHeight - mediaHeight - 28.dp) / (button + 8.dp)).toInt().coerceIn(0, 3)
        val controls = controlsFor(m, config).take(perRow * rows)

        Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ring(m.status, p, if (large) 72.dp else 52.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    if (config.showName) Title(m.name, p, if (large) 18.sp else 16.sp)
                    if (config.showStatus) Body(m.subtitle, p)
                    m.details.take(if (large) 2 else 1).forEach { Body(it, p) }
                }
                CircleIconButton(
                    ImageProvider(R.drawable.ic_w_settings), "Widget settings", settings,
                    modifier = GlanceModifier.size(40.dp), backgroundColor = p.off, contentColor = p.offContent,
                )
            }
            m.second?.takeIf { large }?.let { (name, s) ->
                Spacer(GlanceModifier.height(8.dp))
                Row(
                    GlanceModifier.fillMaxWidth().background(p.chip).cornerRadius(16.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ring(s, p, 28.dp)
                    Spacer(GlanceModifier.width(10.dp))
                    Text(
                        "$name · " + if (s.charging) "charging" else "on battery", maxLines = 1,
                        style = TextStyle(color = p.chipText, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                }
            }
            if (showMedia && m.media != null) {
                Spacer(GlanceModifier.height(8.dp))
                MediaLine(m.media, m.art, p)
            }
            if (controls.isNotEmpty()) {
                Spacer(GlanceModifier.defaultWeight())
                controls.chunked(perRow).forEach { row ->
                    Row(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
                        row.forEachIndexed { i, c ->
                            if (i > 0) Spacer(GlanceModifier.width(8.dp))
                            ControlButton(c, m, p, button, square = true)
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- pieces

    @Composable
    private fun Ring(status: DeviceStatus?, p: Palette, size: Dp, withBackground: Boolean = false) {
        val px = (size.value * 3).roundToInt().coerceIn(48, 360)
        val bmp = RingBitmap.render(
            percent = status?.batteryPercent ?: -1, charging = status?.charging == true, size = px,
            indicator = p.ring, track = p.track, text = p.ringText,
            background = if (withBackground) p.ringBg else null,
        )
        Image(
            ImageProvider(bmp),
            contentDescription = status?.batteryPercent?.takeIf { it >= 0 }?.let { "Battery $it%" } ?: "Battery unknown",
            modifier = GlanceModifier.size(size),
        )
    }

    /** Art (or a note icon), the title, and the artist. */
    @Composable
    private fun MediaLine(media: MediaInfo, art: Bitmap?, p: Palette) {
        Row(
            GlanceModifier.fillMaxWidth().background(p.chip).cornerRadius(18.dp).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (art != null) {
                Image(
                    ImageProvider(art), contentDescription = "Album art",
                    modifier = GlanceModifier.size(36.dp).cornerRadius(12.dp),
                )
            } else {
                Box(GlanceModifier.size(36.dp).background(p.on).cornerRadius(12.dp), contentAlignment = Alignment.Center) {
                    Image(
                        ImageProvider(R.drawable.ic_w_music), contentDescription = null,
                        modifier = GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(p.onContent),
                    )
                }
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    media.title.ifBlank { "Unknown title" }, maxLines = 1,
                    style = TextStyle(color = p.chipText, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                )
                val sub = listOf(media.artist, if (media.playing) "" else "Paused").filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, style = TextStyle(color = p.chipText, fontSize = 11.sp))
            }
        }
    }

    @Composable
    private fun Title(text: String, p: Palette, size: TextUnit) =
        Text(text, maxLines = 1, style = TextStyle(color = p.text, fontSize = size, fontWeight = FontWeight.Bold))

    @Composable
    private fun Body(text: String, p: Palette) =
        Text(text, maxLines = 1, style = TextStyle(color = p.textVariant, fontSize = 12.sp))

    @Composable
    private fun ControlButton(c: WidgetControl, m: Model, p: Palette, size: Dp, square: Boolean) {
        val context = LocalContext.current
        val on = c.isOn(m.status) == true
        val action: Action = if (c == WidgetControl.CLIPBOARD) {
            actionStartActivity(Intent(context, SendClipboardActivity::class.java))
        } else {
            actionRunCallback<WidgetControlAction>(
                actionParametersOf(WidgetControlAction.CONTROL to c.name, WidgetControlAction.LOCAL to m.local)
            )
        }
        val bg = if (on) p.on else p.off
        val fg = if (on) p.onContent else p.offContent
        val modifier = GlanceModifier.size(size)
        if (square) SquareIconButton(ImageProvider(c.icon), c.label, action, modifier, backgroundColor = bg, contentColor = fg)
        else CircleIconButton(ImageProvider(c.icon), c.label, action, modifier, backgroundColor = bg, contentColor = fg)
    }

    /** Buttons that make sense right now: nothing while disconnected, nothing the device can't do. */
    private fun controlsFor(m: Model, config: WidgetConfig): List<WidgetControl> =
        if (!m.connected) emptyList()
        else config.controls.filter {
            it.available(m.status) && !(m.local && (it == WidgetControl.CLIPBOARD || it == WidgetControl.FIND))
        }

    private fun details(config: WidgetConfig, s: DeviceStatus) = listOfNotNull(
        s.network.takeIf { config.showNetwork && it.isNotBlank() },
        s.batteryTempC?.takeIf { config.showTemperature }?.let { "Battery ${it.roundToInt()}°C" },
    )

    @Composable
    private fun palette(context: Context, style: WidgetStyle): Palette {
        val c = GlanceTheme.colors
        fun ColorProvider.argb() = getColor(context).toArgb()
        return when (style) {
            WidgetStyle.VIBRANT -> Palette(
                background = c.primaryContainer, text = c.onPrimaryContainer, textVariant = c.onPrimaryContainer,
                ring = c.primary.argb(), track = c.surface.getColor(context).copy(alpha = 0.6f).toArgb(),
                ringText = c.onPrimaryContainer.argb(),
                on = c.primary, onContent = c.onPrimary, off = c.surface, offContent = c.onSurface,
                chip = ColorProvider(c.surface.getColor(context).copy(alpha = 0.55f)), chipText = c.onPrimaryContainer,
                ringBg = c.surface.getColor(context).copy(alpha = 0.45f).toArgb(),
            )
            WidgetStyle.SUBTLE -> Palette(
                background = ColorProvider(c.surface.getColor(context).copy(alpha = 0.55f)),
                text = c.onSurface, textVariant = c.onSurfaceVariant,
                ring = c.primary.argb(), track = c.surfaceVariant.argb(), ringText = c.onSurface.argb(),
                on = c.primary, onContent = c.onPrimary,
                off = ColorProvider(c.surfaceVariant.getColor(context).copy(alpha = 0.8f)), offContent = c.onSurfaceVariant,
                chip = ColorProvider(c.surfaceVariant.getColor(context).copy(alpha = 0.6f)), chipText = c.onSurfaceVariant,
                ringBg = c.surfaceVariant.getColor(context).copy(alpha = 0.5f).toArgb(),
            )
            WidgetStyle.TINTED -> Palette(
                background = c.widgetBackground, text = c.onSurface, textVariant = c.onSurfaceVariant,
                ring = c.primary.argb(), track = c.secondaryContainer.argb(), ringText = c.onSurface.argb(),
                on = c.primary, onContent = c.onPrimary, off = c.secondaryContainer, offContent = c.onSecondaryContainer,
                chip = c.secondaryContainer, chipText = c.onSecondaryContainer,
                ringBg = c.secondaryContainer.argb().let { (it and 0x00FFFFFF) or (0x80 shl 24) },
            )
        }
    }

    /** The system's own widget corner radius where it exists, so the widget matches its neighbours. */
    private fun GlanceModifier.widgetCorners(): GlanceModifier =
        if (Build.VERSION.SDK_INT >= 31) cornerRadius(android.R.dimen.system_app_widget_background_radius)
        else cornerRadius(24.dp)

    companion object {
        private val TINY = DpSize(40.dp, 40.dp)
        private val ROW_SMALL = DpSize(110.dp, 40.dp)
        private val ROW = DpSize(200.dp, 40.dp)
        private val SQUARE = DpSize(100.dp, 100.dp)
        private val PANEL = DpSize(200.dp, 100.dp)
        private val LARGE = DpSize(200.dp, 170.dp)

        suspend fun refresh(context: Context) = runCatching { KonnectWidget().updateAll(context) }
    }
}

/** Runs a widget button: on the other device, or on this one when the widget shows this device. */
class WidgetControlAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = KonnectApp.instance
        val control = parameters[CONTROL]?.let { runCatching { WidgetControl.valueOf(it) }.getOrNull() } ?: return
        if (parameters[LOCAL] == true) {
            val (action, value) = control.command(app.monitor.status.value) ?: return
            val r = app.controls.execute(action, value)
            app.monitor.refresh()
            if (!r.ok) app.connection.postMessage(r.message)
        } else {
            val (action, value) = control.command(app.connection.remoteStatus.value) ?: return
            app.connection.sendCommand(action, value)
        }
        KonnectWidget.refresh(context)
    }

    companion object {
        val CONTROL = ActionParameters.Key<String>("control")
        val LOCAL = ActionParameters.Key<Boolean>("local")
    }
}

/** Kept so buttons on widgets placed with 2.x keep working until they redraw. */
class FindDeviceAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        KonnectApp.instance.connection.sendCommand(com.konnect.app.core.Action.FIND_DEVICE)
    }
}

class KonnectWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KonnectWidget()
}
