package com.konnect.app.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.ui.components.BatteryRing
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.SegmentedToggle
import com.konnect.app.ui.theme.KonnectTheme
import kotlinx.coroutines.launch

/** Lets you choose what a Konnect widget shows. Opens when the widget is added and from its gear. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // If the user backs out while adding the widget, the launcher removes it.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            KonnectTheme {
                WidgetConfigScreen(
                    load = {
                        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(widgetId)
                        WidgetConfig.from(getAppWidgetState<Preferences>(this, PreferencesGlanceStateDefinition, glanceId))
                    },
                    save = { config ->
                        val glanceId = GlanceAppWidgetManager(this).getGlanceIdBy(widgetId)
                        updateAppWidgetState(this, glanceId) { config.writeTo(it) }
                        KonnectWidget().update(this, glanceId)
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                        finish()
                    },
                    close = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetConfigScreen(
    load: suspend () -> WidgetConfig,
    save: suspend (WidgetConfig) -> Unit,
    close: () -> Unit,
) {
    var config by remember { mutableStateOf(WidgetConfig()) }
    LaunchedEffect(Unit) { runCatching { load() }.onSuccess { config = it } }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Widget") },
                subtitle = { Text("Choose what it shows and which buttons it has") },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.Rounded.Close, "Close") } },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { scope.launch { save(config) } },
                icon = { Icon(Icons.Rounded.Check, null) },
                text = { Text("Done") },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WidgetPreview(config)
                Text(
                    "Resize the widget on your home screen: a single cell shows just the battery ring, " +
                        "and bigger sizes add details and more buttons.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                SectionHeader("Device")
                ConnectedChoice(WidgetDevice.entries, config.device, { it.label }) { config = config.copy(device = it) }

                SectionHeader("Information")
                val info = listOf(
                    Triple("Device name", config.showName) { v: Boolean -> config = config.copy(showName = v) },
                    Triple("Connection & charging", config.showStatus) { v: Boolean -> config = config.copy(showStatus = v) },
                    Triple("Network", config.showNetwork) { v: Boolean -> config = config.copy(showNetwork = v) },
                    Triple("Battery temperature", config.showTemperature) { v: Boolean -> config = config.copy(showTemperature = v) },
                    Triple("Now playing", config.showMedia) { v: Boolean -> config = config.copy(showMedia = v) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    info.forEachIndexed { i, (title, checked, set) ->
                        SegmentedToggle(ListItemDefaults.segmentedShapes(i, info.size), title, null, checked, onChange = set)
                    }
                }

                SectionHeader("Buttons")
                Text(
                    "Tap in the order you want them. Bigger widgets show more of them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WidgetControl.entries.forEach { c ->
                        val index = config.controls.indexOf(c)
                        FilterChip(
                            selected = index >= 0,
                            onClick = {
                                config = config.copy(controls = if (index >= 0) config.controls - c else config.controls + c)
                            },
                            label = { Text(if (index >= 0) "${index + 1}. ${c.label}" else c.label) },
                            leadingIcon = { Icon(painterResource(c.icon), null, Modifier.size(18.dp)) },
                        )
                    }
                }

                SectionHeader("Style")
                ConnectedChoice(WidgetStyle.entries, config.style, { it.label }) { config = config.copy(style = it) }
                Spacer(Modifier.height(96.dp))
            }
        }
    }
}

@Composable
private fun <T> ConnectedChoice(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, o ->
            ToggleButton(
                checked = o == selected,
                onCheckedChange = { onSelect(o) },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f),
            ) { Text(label(o), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** A Compose approximation of the 4×2 widget with the current choices. */
@Composable
private fun WidgetPreview(config: WidgetConfig) {
    val app = KonnectApp.instance
    val state by app.connection.state.collectAsStateWithLifecycle()
    val remote by app.connection.remoteStatus.collectAsStateWithLifecycle()
    val local by app.monitor.status.collectAsStateWithLifecycle()
    val selfName by app.prefs.deviceName.collectAsStateWithLifecycle()
    val link = state as? LinkState.Connected
    val showThis = config.device == WidgetDevice.THIS
    val status: DeviceStatus? = if (showThis) local else remote ?: DeviceStatus(batteryPercent = 76, charging = true)
    val name = if (showThis) selfName else link?.name ?: app.prefs.paired.value.firstOrNull()?.name ?: "Your other device"
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        when (config.style) {
            WidgetStyle.TINTED -> scheme.surfaceContainerHigh
            WidgetStyle.VIBRANT -> scheme.primaryContainer
            WidgetStyle.SUBTLE -> scheme.surfaceVariant.copy(alpha = 0.55f)
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "bg",
    )
    val fg = if (config.style == WidgetStyle.VIBRANT) scheme.onPrimaryContainer else scheme.onSurface

    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).background(
            androidx.compose.ui.graphics.Brush.linearGradient(listOf(scheme.tertiaryContainer, scheme.secondaryContainer)),
            RoundedCornerShape(32.dp),
        ).padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = bg, contentColor = fg, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BatteryRing(status?.batteryPercent ?: -1, status?.charging == true, size = 64.dp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (config.showName) Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (config.showStatus) Text(
                            if (showThis) "This device" else if (status?.charging == true) "Charging · Wi-Fi" else "Connected · Wi-Fi",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (config.showNetwork && !status?.network.isNullOrBlank()) Text(status!!.network, style = MaterialTheme.typography.bodySmall)
                        if (config.showTemperature) Text("Battery ${status?.batteryTempC?.toInt() ?: 31}°C", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (config.device == WidgetDevice.BOTH) {
                    Text("$selfName · ${local.batteryPercent}%", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
                val shown = config.controls.filter { !(showThis && (it == WidgetControl.CLIPBOARD || it == WidgetControl.FIND)) }.take(5)
                if (shown.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        shown.forEach { c ->
                            val on = c.isOn(status) == true
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (on) scheme.primary else if (config.style == WidgetStyle.VIBRANT) scheme.surface else scheme.secondaryContainer,
                                contentColor = if (on) scheme.onPrimary else scheme.onSecondaryContainer,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) { Icon(painterResource(c.icon), c.label, Modifier.size(22.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
