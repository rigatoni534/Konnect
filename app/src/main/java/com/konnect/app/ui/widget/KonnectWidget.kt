package com.konnect.app.ui.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.components.SquareIconButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.clip.SendClipboardActivity
import com.konnect.app.core.Action
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.MainActivity

/**
 * Home-screen widget: the other device's battery (wavy ring), connection, and one-tap actions.
 * Uses GlanceTheme, so it follows the wallpaper's Material You colors.
 */
class KonnectWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme { Content() }
        }
    }

    @Composable
    private fun Content() {
        val app = KonnectApp.instance
        val context = LocalContext.current
        val state by app.connection.state.collectAsState()
        val status by app.connection.remoteStatus.collectAsState()
        val connected = state as? LinkState.Connected
        val wide = LocalSize.current.width >= WIDE.width
        val colors = GlanceTheme.colors

        Row(
            modifier = GlanceModifier.fillMaxSize()
                .background(colors.widgetBackground)
                .cornerRadius(28.dp)
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ring = RingBitmap.render(
                percent = status?.batteryPercent ?: -1,
                charging = status?.charging == true,
                size = 220,
                indicator = colors.primary.getColor(context).toArgb(),
                track = colors.secondaryContainer.getColor(context).toArgb(),
                text = colors.onSurface.getColor(context).toArgb(),
            )
            Image(ImageProvider(ring), contentDescription = "Battery", modifier = GlanceModifier.size(72.dp))
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    connected?.name ?: app.prefs.paired.value.firstOrNull()?.name ?: "Konnect",
                    maxLines = 1,
                    style = TextStyle(color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    subtitle(connected, status),
                    maxLines = 2,
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 12.sp),
                )
            }
            if (wide && connected != null) {
                Spacer(GlanceModifier.width(8.dp))
                SquareIconButton(
                    ImageProvider(R.drawable.ic_tile_clipboard), "Send clipboard",
                    actionStartActivity(Intent(context, SendClipboardActivity::class.java)),
                    modifier = GlanceModifier.size(48.dp),
                )
                Spacer(GlanceModifier.width(6.dp))
                SquareIconButton(
                    ImageProvider(R.drawable.ic_w_find), "Find device",
                    actionRunCallback<FindDeviceAction>(),
                    modifier = GlanceModifier.size(48.dp),
                    backgroundColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                )
            }
        }
    }

    private fun subtitle(c: LinkState.Connected?, s: DeviceStatus?) = when {
        c == null -> "Not connected"
        s == null -> "Connected"
        else -> buildString {
            append(if (s.charging) "Charging" else "Battery")
            append(" · ")
            append(if (c.transport == TransportKind.WIFI) "Wi-Fi" else "Bluetooth")
        }
    }

    companion object {
        private val SMALL = DpSize(140.dp, 90.dp)
        private val WIDE = DpSize(250.dp, 90.dp)

        suspend fun refresh(context: Context) = runCatching { KonnectWidget().updateAll(context) }
    }
}

class FindDeviceAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        KonnectApp.instance.connection.sendCommand(Action.FIND_DEVICE)
    }
}

class KonnectWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KonnectWidget()
}
