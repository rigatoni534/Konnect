package com.konnect.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.SegmentedListItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.konnect.app.ui.components.segmentedColors
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.DiscoveredDevice
import com.konnect.app.core.KONNECT_PORT
import com.konnect.app.core.LinkState
import com.konnect.app.ui.components.DeviceAvatar
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.label
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PairSection() {
    val app = KonnectApp.instance
    val wifiFound by app.connection.wifi.found.collectAsStateWithLifecycle()
    val btDevices by produceState(emptyList<DiscoveredDevice>()) {
        while (true) {
            value = app.connection.bluetooth.bondedDevices()
            delay(5_000)
        }
    }
    val addresses by produceState(emptyList<String>()) {
        while (true) {
            value = app.connection.wifi.localAddresses()
            delay(5_000)
        }
    }
    val isChromebook = app.prefs.kind == DeviceKind.CHROMEBOOK

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiscoveryIllustration(isChromebook)
            Text(
                "Searching for devices",
                style = MaterialTheme.typography.headlineMediumEmphasized,
                textAlign = TextAlign.Center,
            )
            Text(
                "Open Konnect on your ${if (isChromebook) "phone" else "Chromebook"}. Devices on the same " +
                    "Wi-Fi show up here automatically.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }

    SectionHeader("On this Wi-Fi")
    if (wifiFound.isEmpty()) {
        EmptyDevices()
    } else {
        DeviceList(wifiFound)
    }

    if (btDevices.isNotEmpty()) {
        SectionHeader("Bluetooth (paired in system settings)")
        DeviceList(btDevices)
    }

    SectionHeader("Connect by address")
    ManualConnect(addresses, isChromebook)
}

/** Three overlapping expressive shapes around a loading indicator: the "looking for devices" illustration. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscoveryIllustration(isChromebook: Boolean) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(width = 240.dp, height = 112.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = MaterialShapes.Clover4Leaf.toShape(), color = c.tertiaryContainer,
            modifier = Modifier.size(84.dp).align(Alignment.CenterStart),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (isChromebook) Icons.Rounded.Laptop else Icons.Rounded.PhoneAndroid, null,
                    Modifier.size(34.dp), tint = c.onTertiaryContainer,
                )
            }
        }
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(), color = c.secondaryContainer,
            modifier = Modifier.size(84.dp).align(Alignment.CenterEnd),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (isChromebook) Icons.Rounded.PhoneAndroid else Icons.Rounded.Laptop, null,
                    Modifier.size(34.dp), tint = c.onSecondaryContainer,
                )
            }
        }
        ContainedLoadingIndicator(Modifier.size(72.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyDevices() {
    val c = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(shape = MaterialShapes.Pill.toShape(), color = c.surfaceContainerHighest, modifier = Modifier.size(width = 56.dp, height = 40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Wifi, null, Modifier.size(22.dp), tint = c.onSurfaceVariant)
                }
            }
            Text(
                "Nothing yet. Keep this screen open while the other device starts Konnect.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeviceList(devices: List<DiscoveredDevice>) {
    val app = KonnectApp.instance
    val gap = ListItemDefaults.SegmentedGap
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        devices.forEachIndexed { i, d ->
            SegmentedListItem(
                onClick = { app.connection.connect(d) },
                shapes = ListItemDefaults.segmentedShapes(i, devices.size),
                colors = segmentedColors(),
                leadingContent = { DeviceAvatar(d.kind, size = 48.dp) },
                supportingContent = {
                    Text(if (d.host != null) "${d.kind.label()} · ${d.host}" else "Bluetooth · ${d.bluetoothAddress}")
                },
                trailingContent = {
                    Icon(if (d.host != null) Icons.Rounded.Wifi else Icons.Rounded.Bluetooth, null)
                },
            ) { Text(d.name, style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}

@Composable
private fun ManualConnect(addresses: List<String>, isChromebook: Boolean) {
    val app = KonnectApp.instance
    var host by rememberSaveable { mutableStateOf("") }
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (addresses.isEmpty()) "This device has no network address right now."
                else "This device: " + addresses.joinToString { "$it:${app.connection.wifi.listeningPort}" },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (isChromebook) {
                Text(
                    "Tip: on a Chromebook, start the connection from here by typing the phone's address. " +
                        "Phones can't always reach Android apps running inside ChromeOS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    label = { Text("Other device's IP") },
                    placeholder = { Text("192.168.1.20") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = host.isNotBlank(),
                    onClick = {
                        val parts = host.split(":")
                        app.connection.connectManual(parts[0], parts.getOrNull(1)?.toIntOrNull() ?: KONNECT_PORT)
                    },
                ) { Text("Connect") }
            }
        }
    }
}

/** Both screens show the same 6-digit code; matching codes prove nobody is in the middle. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PairingDialog(state: LinkState.Pairing) {
    val app = KonnectApp.instance
    LaunchedEffect(state.code) { app.monitor.refresh() }
    AlertDialog(
        onDismissRequest = {},
        icon = { DeviceAvatar(state.peerKind, size = 64.dp, polygon = MaterialShapes.Sunny, container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary) },
        title = { Text("Pair with ${state.peerName}?", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Make sure ${state.peerName} shows the same code.",
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(20.dp))
                val chunks = state.code.chunked(3)
                Row(
                    Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "Pairing code " + state.code.toList().joinToString(" ")
                    },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    chunks.forEach { chunk ->
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            chunk.forEachIndexed { i, ch ->
                                // Outer digits get the big corners, so each group reads as one block.
                                val r = 16.dp
                                val small = 4.dp
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = if (i == 0) r else small, bottomStart = if (i == 0) r else small,
                                        topEnd = if (i == chunk.lastIndex) r else small,
                                        bottomEnd = if (i == chunk.lastIndex) r else small,
                                    ),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(width = 34.dp, height = 56.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            ch.toString(),
                                            style = MaterialTheme.typography.headlineMediumEmphasized,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(state.localAccepted) {
                    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Waiting for ${state.peerName}…")
                    }
                }
            }
        },
        confirmButton = {
            Button(shapes = ButtonDefaults.shapes(), enabled = !state.localAccepted, onClick = { app.connection.respondToPairing(true) }) {
                Text("Codes match")
            }
        },
        dismissButton = {
            TextButton(onClick = { app.connection.respondToPairing(false) }) { Text("Cancel") }
        },
    )
}
