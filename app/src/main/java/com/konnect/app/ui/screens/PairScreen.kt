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
import androidx.compose.material3.Button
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
            LoadingIndicator(Modifier.size(72.dp))
            Text("Searching for devices", style = MaterialTheme.typography.headlineSmall)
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
        Text(
            "Nothing yet…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    wifiFound.forEach { DeviceRow(it) }

    if (btDevices.isNotEmpty()) {
        SectionHeader("Bluetooth (paired in system settings)")
        btDevices.forEach { DeviceRow(it) }
    }

    SectionHeader("Connect by address")
    ManualConnect(addresses, isChromebook)
}

@Composable
private fun DeviceRow(d: DiscoveredDevice) {
    val app = KonnectApp.instance
    Surface(
        onClick = { app.connection.connect(d) },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            leadingContent = { DeviceAvatar(d.kind, size = 44.dp) },
            headlineContent = { Text(d.name) },
            supportingContent = {
                Text(
                    if (d.host != null) "${d.kind.label()} · ${d.host}" else "Bluetooth · ${d.bluetoothAddress}"
                )
            },
            trailingContent = {
                Icon(if (d.host != null) Icons.Rounded.Wifi else Icons.Rounded.Bluetooth, null)
            },
        )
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
        icon = { DeviceAvatar(state.peerKind, size = 56.dp, polygon = MaterialShapes.Sunny) },
        title = { Text("Pair with ${state.peerName}?") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Make sure ${state.peerName} shows the same code.",
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(16.dp))
                Box(contentAlignment = Alignment.Center) {
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(180.dp),
                    ) {}
                    Text(
                        state.code.chunked(3).joinToString(" "),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 34.sp,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (state.localAccepted) {
                    Spacer(Modifier.size(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Waiting for ${state.peerName}…")
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = !state.localAccepted, onClick = { app.connection.respondToPairing(true) }) {
                Text("Codes match")
            }
        },
        dismissButton = {
            TextButton(onClick = { app.connection.respondToPairing(false) }) { Text("Cancel") }
        },
    )
}
