package com.konnect.app.ui.screens

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.rememberCoroutineScope
import com.konnect.app.update.Updater
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.BuildConfig
import com.konnect.app.KonnectApp
import com.konnect.app.core.SyncSettings
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.service.Notifications
import com.konnect.app.ui.components.DeviceAvatar
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.label

@Composable
fun SettingsScreen() {
    val app = KonnectApp.instance
    val context = LocalContext.current
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val paired by app.prefs.paired.collectAsStateWithLifecycle()
    val name by app.prefs.deviceName.collectAsStateWithLifecycle()
    var nameField by remember(name) { mutableStateOf(name) }
    // Re-read permission state whenever we come back from a system settings screen.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }

    fun update(block: (SyncSettings) -> SyncSettings) = app.prefs.updateSettings(block)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 4.dp, top = 8.dp))

            SectionHeader("This device")
            OutlinedTextField(
                value = nameField,
                onValueChange = { nameField = it },
                label = { Text("Name shown to your other device") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("${app.prefs.kind.label()} · saved when you leave this field") },
                trailingIcon = {
                    if (nameField != name && nameField.isNotBlank()) {
                        IconButton(onClick = { app.prefs.setDeviceName(nameField.trim()) }) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Save name")
                        }
                    }
                },
            )

            SectionHeader("Sync")
            Group {
                Toggle("Clipboard sharing", "Copy on one device, paste on the other", settings.clipboard) { v ->
                    update { it.copy(clipboard = v) }
                }
                Toggle(
                    "Send clipboard when Konnect opens",
                    "Android only lets the app on screen read the clipboard",
                    settings.clipboardAutoSend,
                    enabled = settings.clipboard,
                ) { v -> update { it.copy(clipboardAutoSend = v) } }
                Toggle("Notification sharing", "Mirror notifications in both directions", settings.notifications) { v ->
                    update { it.copy(notifications = v) }
                }
                Toggle("Allow remote control", "Let the other device use quick controls on this one", settings.allowRemoteControl) { v ->
                    update { it.copy(allowRemoteControl = v) }
                }
            }

            SectionHeader("Remote access")
            Text(
                "What the other device may do on this one. Each also needs wireless ADB set up in the Remote tab (camera works without it while Konnect is open).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
            Group {
                Toggle("Terminal", "Run shell commands here without asking each time", settings.allowRemoteShell) { v ->
                    update { it.copy(allowRemoteShell = v) }
                }
                Toggle("Screen", "View and control this screen without asking each time", settings.allowRemoteScreen) { v ->
                    update { it.copy(allowRemoteScreen = v) }
                }
                Toggle("Camera", "Use this camera without asking each time", settings.allowRemoteCamera) { v ->
                    update { it.copy(allowRemoteCamera = v) }
                }
            }

            SectionHeader("Device watch")
            Group {
                Toggle("Low battery", "Alert when the other device drops to 15%", settings.watchLowBattery) { v ->
                    update { it.copy(watchLowBattery = v) }
                }
                Toggle("Fully charged", "Alert when the other device reaches 100%", settings.watchCharged) { v ->
                    update { it.copy(watchCharged = v) }
                }
                Toggle("Left behind", "Alert when the other device drops out of range unexpectedly", settings.watchLeftBehind) { v ->
                    update { it.copy(watchLeftBehind = v) }
                }
            }

            SectionHeader("Updates")
            UpdatesGroup(settings) { block -> update(block) }

            SectionHeader("Connection")
            Group {
                Toggle("Wi-Fi", "Fast link on the same network (discovered automatically)", settings.wifiTransport) { v ->
                    update { it.copy(wifiTransport = v) }
                }
                Toggle("Bluetooth", "Works without Wi-Fi. Pair the devices in system Bluetooth settings first.", settings.bluetoothTransport) { v ->
                    update { it.copy(bluetoothTransport = v) }
                }
            }

            SectionHeader("Permissions")
            key(resumes) {
                Group {
                    val nm = context.getSystemService(NotificationManager::class.java)
                    PermissionRow(
                        "Show notifications",
                        Notifications.canPost(context),
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                    PermissionRow(
                        "Notification access (share notifications)",
                        NotificationMirrorService.isEnabled(context),
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                    )
                    PermissionRow(
                        "Do Not Disturb access (silent mode, DND)",
                        nm.isNotificationPolicyAccessGranted,
                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                    )
                    PermissionRow(
                        "Display over other apps (open Wi-Fi panel instantly)",
                        Settings.canDrawOverlays(context),
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                    PermissionRow(
                        "Bluetooth & nearby devices",
                        app.connection.bluetooth.hasPermission(),
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    )
                }
            }

            SectionHeader("Paired devices")
            if (paired.isEmpty()) {
                Text("None yet", modifier = Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Group {
                paired.forEach { d ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        leadingContent = { DeviceAvatar(d.kind, size = 40.dp) },
                        headlineContent = { Text(d.name) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    d.kind.label(),
                                    d.lastHost?.let { "Wi-Fi $it" },
                                    d.lastBluetoothAddress?.let { "Bluetooth" },
                                ).joinToString(" · ")
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { app.connection.forget(d.deviceId) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Forget ${d.name}")
                            }
                        },
                    )
                }
            }

            SectionHeader("About")
            Text(
                "Konnect ${BuildConfig.VERSION_NAME} · " +
                    if (BuildConfig.FLAVOR == "direct") "Direct-control build: Wi-Fi and Bluetooth switch instantly."
                    else "Standard build: Wi-Fi and Bluetooth requests open the system panel.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
            Text(
                "Everything travels directly between your devices, end-to-end encrypted (ECDH P-256 + AES-256-GCM). No cloud.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 24.dp),
            )
        }
    }

    // Save name when leaving the screen.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (nameField.isNotBlank() && nameField != name) app.prefs.setDeviceName(nameField.trim())
    }
}

@Composable
private fun UpdatesGroup(settings: SyncSettings, update: ((SyncSettings) -> SyncSettings) -> Unit) {
    val app = KonnectApp.instance
    val state by app.updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Group {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            leadingContent = {
                when (state) {
                    is Updater.State.Checking, is Updater.State.Installing -> LoadingIndicator(Modifier.size(40.dp))
                    is Updater.State.Downloading -> CircularWavyProgressIndicator(
                        progress = { (state as Updater.State.Downloading).progress },
                        modifier = Modifier.size(40.dp),
                    )
                    is Updater.State.Available -> Icon(Icons.Rounded.NewReleases, null, tint = MaterialTheme.colorScheme.primary)
                    is Updater.State.Failed -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                    else -> Icon(Icons.Rounded.SystemUpdate, null)
                }
            },
            headlineContent = {
                Text(
                    when (val s = state) {
                        Updater.State.Idle -> "Konnect ${BuildConfig.VERSION_NAME}"
                        Updater.State.Checking -> "Checking for updates…"
                        is Updater.State.Downloading -> "Downloading update… ${(s.progress * 100).toInt()}%"
                        is Updater.State.UpToDate -> "You're up to date"
                        is Updater.State.Available -> "Konnect ${s.version} is ready"
                        Updater.State.Installing -> "Installing…"
                        is Updater.State.Failed -> "Couldn't check for updates"
                    }
                )
            },
            supportingContent = {
                val s = state
                Text(
                    when (s) {
                        is Updater.State.Available -> s.notes.lineSequence().filter { it.isNotBlank() }.take(3).joinToString("\n").ifBlank { "Tap Install to update" }
                        is Updater.State.Failed -> s.message
                        else -> "Installed: ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}) · from GitHub Releases"
                    },
                    maxLines = 3,
                )
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            val busy = state is Updater.State.Checking || state is Updater.State.Downloading || state is Updater.State.Installing
            OutlinedButton(onClick = { scope.launch { app.updater.check(true) } }, enabled = !busy) { Text("Check now") }
            if (state is Updater.State.Available) {
                Button(onClick = { app.updater.installDownloaded() }) { Text("Install") }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surface)
        Toggle("Check automatically", "Look for new versions about twice a day", settings.autoUpdateCheck) { v ->
            update { it.copy(autoUpdateCheck = v) }
        }
        Toggle("Include pre-releases", "Get beta builds before they're final", settings.includePrereleases) { v ->
            update { it.copy(includePrereleases = v) }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        modifier = Modifier.padding(vertical = 2.dp),
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.surface)
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, intent: Intent) {
    val context = LocalContext.current
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        headlineContent = { Text(title) },
        supportingContent = { Text(if (granted) "Allowed" else "Tap to allow") },
        leadingContent = {
            Icon(
                if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        },
        modifier = Modifier.clickable(enabled = !granted) {
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
    )
}
