package com.konnect.app.ui.screens

import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.derivedStateOf
import com.konnect.app.ui.components.ScreenScaffold
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.graphics.shapes.Morph
import com.konnect.app.ui.components.MorphShape
import com.konnect.app.ui.components.icon
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.AirplanemodeInactive
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.Action
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DeviceStatus
import com.konnect.app.core.LinkState
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.components.BatteryRing
import com.konnect.app.ui.components.ControlTile
import com.konnect.app.ui.components.DeviceAvatar
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun HomeScreen(onOpenSettings: () -> Unit) {
    val app = KonnectApp.instance
    val state by app.connection.state.collectAsStateWithLifecycle()
    val paired by app.prefs.paired.collectAsStateWithLifecycle()
    var showPairing by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(
        title = "Konnect",
        subtitle = when (val s = state) {
            is LinkState.Connected -> "Linked with ${s.name}"
            is LinkState.Pairing -> "Pairing…"
            is LinkState.Connecting -> "Connecting…"
            LinkState.Idle -> "Your Chromebook and phone, together"
        },
        floatingActionButton = { (state as? LinkState.Connected)?.let { QuickActionsMenu(it) } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 1120.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val s = state) {
                    is LinkState.Connected -> ConnectedContent(s)
                    is LinkState.Connecting -> SearchingCard("Connecting to ${s.target}…", null)
                    else -> {
                        if (paired.isEmpty() || showPairing) {
                            PairSection()
                        } else {
                            SearchingCard(
                                "Looking for ${paired.joinToString { it.name }}…",
                                "Keep Konnect installed on both devices, on the same Wi-Fi or with Bluetooth on.",
                            )
                            OutlinedButton(onClick = { showPairing = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                                Text("Pair or connect manually")
                            }
                        }
                    }
                }
                // Room for the floating action button menu.
                Spacer(Modifier.size(96.dp))
            }
        }
    }
}

/** Expressive FAB menu with the most common one-tap actions. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickActionsMenu(link: LinkState.Connected) {
    val app = KonnectApp.instance
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sendFiles = com.konnect.app.ui.components.rememberSendFilesLauncher()
    BackHandler(expanded) { expanded = false }
    FloatingActionButtonMenu(
        expanded = expanded,
        button = {
            ToggleFloatingActionButton(checked = expanded, onCheckedChange = { expanded = it }) {
                val icon by remember { derivedStateOf { if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Bolt } }
                Icon(icon, contentDescription = if (expanded) "Close quick actions" else "Quick actions", modifier = Modifier.animateIcon({ checkedProgress }))
            }
        },
    ) {
        FloatingActionButtonMenuItem(
            onClick = {
                expanded = false
                context.startActivity(Intent(context, com.konnect.app.clip.SendClipboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            icon = { Icon(Icons.Rounded.ContentPaste, null) },
            text = { Text("Send clipboard") },
        )
        if (link.revision >= 3) {
            FloatingActionButtonMenuItem(
                onClick = { expanded = false; sendFiles() },
                icon = { Icon(Icons.Rounded.UploadFile, null) },
                text = { Text("Send files") },
            )
        }
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; app.connection.sendCommand(Action.FIND_DEVICE) },
            icon = { Icon(Icons.Rounded.NotificationsActive, null) },
            text = { Text("Ring ${link.name}") },
        )
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; com.konnect.app.ui.MainActivity.navRequests.value = "remote" },
            icon = { Icon(Icons.Rounded.SettingsRemote, null) },
            text = { Text("Remote control") },
        )
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; app.connection.disconnect() },
            icon = { Icon(Icons.Rounded.LinkOff, null) },
            text = { Text("Disconnect") },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchingCard(title: String, subtitle: String?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            androidx.compose.material3.ContainedLoadingIndicator(Modifier.size(64.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Connected
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedContent(link: LinkState.Connected) {
    val app = KonnectApp.instance
    val remote by app.connection.remoteStatus.collectAsStateWithLifecycle()
    val local by app.monitor.status.collectAsStateWithLifecycle()
    val selfName by app.prefs.deviceName.collectAsStateWithLifecycle()
    var targetRemote by rememberSaveable { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    val wide = LocalConfiguration.current.screenWidthDp >= 840
    val status = if (targetRemote) remote else local
    val targetName = if (targetRemote) link.name else selfName
    val run: (Action, Float?) -> Unit = { action, value ->
        if (targetRemote) {
            app.connection.sendCommand(action, value)
        } else {
            scope.launch {
                val r = withContext(Dispatchers.Default) { app.controls.execute(action, value) }
                app.connection.postMessage(r.message)
            }
        }
    }

    val summary: @Composable ColumnScope.() -> Unit = {
        DeviceHeroCard(link, remote)
        com.konnect.app.ui.components.TransfersCard(Modifier.fillMaxWidth())
        if (wide) ClipboardCard(link.name)
    }
    val controls: @Composable ColumnScope.() -> Unit = {
        // Which device the controls below act on (connected button group).
        SectionHeader("Quick controls")
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            ToggleButton(
                checked = targetRemote,
                onCheckedChange = { targetRemote = true },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Text(link.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ToggleButton(
                checked = !targetRemote,
                onCheckedChange = { targetRemote = false },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Text("This ${app.prefs.kind.label().lowercase()}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (status == null) {
            SearchingCard("Getting ${link.name}'s status…", null)
        } else {
            ControlsGrid(status, targetName, isRemote = targetRemote, linkTransport = link.transport, run = run)
            // What's playing on the other device (Konnect 3.1); emits nothing when nothing plays.
            if (targetRemote) com.konnect.app.ui.components.NowPlayingCard(Modifier.fillMaxWidth())
            MediaCard(status, run)
        }
        if (!wide) ClipboardCard(link.name)
    }

    if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(0.9f), verticalArrangement = Arrangement.spacedBy(16.dp), content = summary)
            Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(16.dp), content = controls)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            summary()
            controls()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeviceHeroCard(link: LinkState.Connected, status: DeviceStatus?, modifier: Modifier = Modifier) {
    val app = KonnectApp.instance
    val scheme = MaterialTheme.colorScheme
    val charging = status?.charging == true
    // The avatar morphs from a calm cookie to a sunny burst while the device charges, and turns slowly.
    val morph = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Sunny) }
    val progress by animateFloatAsState(
        if (charging) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "avatarMorph",
    )
    val turn = rememberInfiniteTransition(label = "avatarTurn")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing)), label = "turn")
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer),
        modifier = modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.size(80.dp).graphicsLayer { rotationZ = turn.value },
                        shape = MorphShape(morph, progress),
                        color = scheme.primary,
                    ) {}
                    Icon(
                        link.kind.icon(), contentDescription = link.kind.label(),
                        modifier = Modifier.size(36.dp), tint = scheme.onPrimary,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(link.name, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${link.kind.label()} · via ${if (link.transport == TransportKind.WIFI) "Wi-Fi" else "Bluetooth"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val extra = status?.let {
                        listOfNotNull(
                            it.network.takeIf { n ->
                                n.isNotBlank() && !(n == "Wi-Fi" && link.transport == TransportKind.WIFI)
                            },
                            it.batteryTempC?.let { t -> "${t.roundToInt()}°C" },
                        ).joinToString(" · ")
                    }
                    if (!extra.isNullOrEmpty()) Text(extra, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (status != null && status.batteryPercent >= 0) {
                    BatteryRing(
                        status.batteryPercent, status.charging, size = 72.dp, showLabel = false,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f),
                    )
                    Column(Modifier.weight(1f)) {
                        Text("${status.batteryPercent}%", style = MaterialTheme.typography.displaySmallEmphasized)
                        Text(
                            if (status.charging) "Charging" else "Battery",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                FilledTonalButton(
                    onClick = { app.connection.disconnect() },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surfaceContainerLowest, contentColor = scheme.onSurface,
                    ),
                ) {
                    Icon(Icons.Rounded.LinkOff, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Disconnect")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlsGrid(
    status: DeviceStatus,
    targetName: String,
    isRemote: Boolean,
    linkTransport: TransportKind,
    run: (Action, Float?) -> Unit,
) {
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var ringing by remember { mutableStateOf(false) }
    val caps = status.caps

    val tiles = buildList<@Composable (Modifier) -> Unit> {
        add { m ->
            ControlTile(
                icon = if (status.wifiOn) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                label = "Wi-Fi",
                sublabel = if (status.wifiOn) "On" else "Off",
                checked = status.wifiOn,
                modifier = m,
                onClick = {
                    val turnOn = !status.wifiOn
                    val action = { run(Action.WIFI_SET, if (turnOn) 1f else 0f) }
                    if (isRemote && !turnOn && linkTransport == TransportKind.WIFI && caps.directWifi) {
                        confirm = "Turning off Wi-Fi on $targetName will drop this connection. Konnect will try to " +
                            "reconnect over Bluetooth if both devices have it on." to action
                    } else action()
                },
            )
        }
        add { m ->
            ControlTile(
                icon = if (status.bluetoothOn) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled,
                label = "Bluetooth",
                sublabel = if (status.bluetoothOn) "On" else "Off",
                checked = status.bluetoothOn,
                modifier = m,
                onClick = {
                    val turnOn = !status.bluetoothOn
                    val action = { run(Action.BLUETOOTH_SET, if (turnOn) 1f else 0f) }
                    if (isRemote && !turnOn && linkTransport == TransportKind.BLUETOOTH && caps.directBluetooth) {
                        confirm = "Turning off Bluetooth on $targetName will drop this connection." to action
                    } else action()
                },
            )
        }
        add { m ->
            ControlTile(
                icon = Icons.Rounded.DoNotDisturbOn,
                label = "Do Not Disturb",
                sublabel = if (!caps.dnd) "Needs access" else if (status.dndOn) "On" else "Off",
                checked = status.dndOn,
                modifier = m,
                onClick = { run(Action.DND_SET, if (status.dndOn) 0f else 1f) },
            )
        }
        if (caps.torch) add { m ->
            ControlTile(
                icon = if (status.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                label = "Flashlight",
                sublabel = if (status.torchOn) "On" else "Off",
                checked = status.torchOn,
                modifier = m,
                onClick = { run(Action.TORCH_SET, if (status.torchOn) 0f else 1f) },
            )
        }
        if (caps.ringer) add { m ->
            val (icon, text) = when (status.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.VolumeOff to "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration to "Vibrate"
                else -> Icons.AutoMirrored.Rounded.VolumeUp to "Sound on"
            }
            ControlTile(
                icon = icon,
                label = "Ringer",
                sublabel = text,
                checked = status.ringerMode != AudioManager.RINGER_MODE_NORMAL,
                modifier = m,
                onClick = { run(Action.RINGER_CYCLE, null) },
            )
        }
        add { m ->
            ControlTile(
                icon = Icons.Rounded.NotificationsActive,
                label = if (isRemote) "Find device" else "Ring",
                sublabel = if (ringing) "Ringing — tap to stop" else "Ring loudly for 30 s",
                checked = ringing,
                modifier = m,
                onClick = {
                    ringing = !ringing
                    run(if (ringing) Action.FIND_DEVICE else Action.STOP_FIND_DEVICE, null)
                },
            )
        }
        if (status.adbConnected) {
            if (caps.telephony) add { m ->
                ControlTile(
                    icon = if (status.mobileDataOn) Icons.Rounded.SignalCellularAlt else Icons.Rounded.SignalCellularOff,
                    label = "Mobile data",
                    sublabel = if (status.mobileDataOn) "On" else "Off",
                    checked = status.mobileDataOn,
                    modifier = m,
                    onClick = { run(Action.MOBILE_DATA_SET, if (status.mobileDataOn) 0f else 1f) },
                )
            }
            add { m ->
                ControlTile(
                    icon = if (status.airplaneOn) Icons.Rounded.AirplanemodeActive else Icons.Rounded.AirplanemodeInactive,
                    label = "Airplane mode",
                    sublabel = if (status.airplaneOn) "On" else "Off",
                    checked = status.airplaneOn,
                    modifier = m,
                    onClick = {
                        val turnOn = !status.airplaneOn
                        val action = { run(Action.AIRPLANE_SET, if (turnOn) 1f else 0f) }
                        if (isRemote && turnOn) {
                            confirm = "Airplane mode turns off the radios on $targetName and will drop this connection." to action
                        } else action()
                    },
                )
            }
            add { m ->
                ControlTile(
                    icon = if (status.locationOn) Icons.Rounded.LocationOn else Icons.Rounded.LocationOff,
                    label = "Location",
                    sublabel = if (status.locationOn) "On" else "Off",
                    checked = status.locationOn,
                    modifier = m,
                    onClick = { run(Action.LOCATION_SET, if (status.locationOn) 0f else 1f) },
                )
            }
            add { m ->
                ControlTile(
                    icon = Icons.Rounded.Lock,
                    label = "Lock screen",
                    sublabel = "Turn the screen off",
                    checked = false,
                    modifier = m,
                    onClick = { run(Action.LOCK_SCREEN, null) },
                )
            }
        }
        if (!caps.directWifi) add { m ->
            ControlTile(
                icon = Icons.Rounded.SettingsEthernet,
                label = "Internet panel",
                sublabel = "Wi-Fi, mobile data…",
                checked = false,
                modifier = m,
                onClick = { run(Action.OPEN_INTERNET_PANEL, null) },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (status.adbConnected && status.brightness >= 0f) {
            BrightnessRow(status.brightness) { run(Action.BRIGHTNESS_SET, it) }
        }
        if (!caps.directWifi) {
            Text(
                "Android doesn't let apps switch Wi-Fi or Bluetooth directly, so Konnect opens the " +
                    "system toggle on $targetName. For one-tap switching, set up wireless ADB on " +
                    "$targetName in the Remote tab, or install the \"direct\" build.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    confirm?.let { (text, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Are you sure?") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { action(); confirm = null }) { Text("Turn off") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BrightnessRow(current: Float, onSet: (Float) -> Unit) {
    var value by remember(current) { mutableFloatStateOf(current) }
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.BrightnessMedium, contentDescription = "Screen brightness")
            Slider(
                value = value,
                onValueChange = { value = it },
                onValueChangeFinished = { onSet(value) },
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            Text("${(value * 100).roundToInt()}%", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MediaCard(status: DeviceStatus, run: (Action, Float?) -> Unit) {
    var volume by remember(status.mediaVolume) { mutableFloatStateOf(status.mediaVolume) }
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Media", style = MaterialTheme.typography.titleMediumEmphasized)
            // Expressive icon buttons: their shape morphs when pressed; play/pause is the wide one.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val side = IconButtonDefaults.mediumContainerSize()
                val wide = IconButtonDefaults.mediumContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)
                FilledTonalIconButton(
                    onClick = { run(Action.MEDIA_PREVIOUS, null) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(side),
                ) { Icon(Icons.Rounded.SkipPrevious, "Previous") }
                FilledIconButton(
                    onClick = { run(Action.MEDIA_PLAY_PAUSE, null) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(wide),
                ) { Icon(Icons.Rounded.PlayArrow, "Play or pause", Modifier.size(28.dp)) }
                FilledTonalIconButton(
                    onClick = { run(Action.MEDIA_NEXT, null) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(side),
                ) { Icon(Icons.Rounded.SkipNext, "Next") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Media volume")
                Slider(
                    value = volume,
                    onValueChange = { volume = it },
                    onValueChangeFinished = { run(Action.MEDIA_VOLUME_SET, volume) },
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Text("${(volume * 100).roundToInt()}%", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClipboardCard(peerName: String) {
    val app = KonnectApp.instance
    val context = LocalContext.current
    val clip by app.connection.lastClip.collectAsStateWithLifecycle()
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ContentPaste, null)
                Spacer(Modifier.size(8.dp))
                Text("Shared clipboard", style = MaterialTheme.typography.titleMediumEmphasized)
            }
            AnimatedVisibility(clip != null) {
                clip?.let { c ->
                    Column {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    (if (c.incoming) "From $peerName" else "Sent") + " · " +
                                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.time))
                                )
                            },
                            leadingIcon = {
                                Icon(if (c.incoming) Icons.Rounded.CallReceived else Icons.Rounded.CallMade, null, Modifier.size(18.dp))
                            },
                        )
                        Text(c.text, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (clip == null) {
                Text(
                    "Copy something on either device: it's sent automatically when you open Konnect, " +
                        "or use the \"Send clipboard\" quick setting / notification button.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    val text = context.getSystemService(ClipboardManager::class.java).primaryClip
                        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (text.isNullOrEmpty()) app.connection.postMessage("Your clipboard is empty")
                    else if (!app.connection.sendClipboard(text)) app.connection.postMessage("Clipboard sync is off in Settings")
                },
            ) {
                Icon(Icons.Rounded.Send, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Send my clipboard to $peerName", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
