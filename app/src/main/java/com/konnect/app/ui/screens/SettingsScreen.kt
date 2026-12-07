package com.konnect.app.ui.screens

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.konnect.app.device.Permissions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.PhotoLibrary
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.service.Notifications
import com.konnect.app.ui.components.DeviceAvatar
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.components.segmentedColors
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.SegmentedToggle
import com.konnect.app.ui.components.Segments
import com.konnect.app.ui.components.label
import com.konnect.app.ui.widget.KonnectWidgetReceiver
import com.konnect.app.update.Updater
import kotlinx.coroutines.launch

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

    ScreenScaffold("Settings", "Konnect ${BuildConfig.VERSION_NAME}") { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                Segments(
                    { s -> SegmentedToggle(s, "Clipboard sharing", "Copy on one device, paste on the other", settings.clipboard) { v -> update { it.copy(clipboard = v) } } },
                    { s ->
                        SegmentedToggle(
                            s, "Send clipboard when Konnect opens", "Android only lets the app on screen read the clipboard",
                            settings.clipboardAutoSend, enabled = settings.clipboard,
                        ) { v -> update { it.copy(clipboardAutoSend = v) } }
                    },
                    { s -> SegmentedToggle(s, "Notification sharing", "Mirror notifications in both directions", settings.notifications) { v -> update { it.copy(notifications = v) } } },
                    { s -> SegmentedToggle(s, "Allow quick controls", "Let the other device use quick controls on this one", settings.allowRemoteControl) { v -> update { it.copy(allowRemoteControl = v) } } },
                    { s -> SegmentedToggle(s, "Receive files", "Save files the other device sends to Downloads/Konnect", settings.receiveFiles) { v -> update { it.copy(receiveFiles = v) } } },
                    { s -> SegmentedToggle(s, "Now playing", "Share what's playing, and show what's playing on the other device", settings.nowPlaying) { v ->
                        update { it.copy(nowPlaying = v) }
                        if (v && app.connection.peerSupports(3)) app.nowPlayingHost.onConnected()
                    } },
                    if (Permissions.hasTelephony(context)) {
                        { s -> SegmentedToggle(s, "Call alerts", "Show incoming calls on the other device", settings.shareCalls) { v -> update { it.copy(shareCalls = v) } } }
                    } else null,
                )

                SectionHeader("Remote access")
                Hint("Lets the other device do these without asking each time. Screen and terminal also need wireless ADB (Remote tab).")
                Segments(
                    { s -> SegmentedToggle(s, "Terminal", "Run shell commands on this device", settings.allowRemoteShell, leading = { Icon(Icons.Rounded.Terminal, null) }) { v -> update { it.copy(allowRemoteShell = v) } } },
                    { s -> SegmentedToggle(s, "Screen", "View and control this screen", settings.allowRemoteScreen, leading = { Icon(Icons.Rounded.ScreenShare, null) }) { v -> update { it.copy(allowRemoteScreen = v) } } },
                    { s -> SegmentedToggle(s, "Camera", "Use this device's camera", settings.allowRemoteCamera, leading = { Icon(Icons.Rounded.Camera, null) }) { v -> update { it.copy(allowRemoteCamera = v) } } },
                    if (Permissions.hasTelephony(context)) {
                        { s -> SegmentedToggle(s, "Messages", "Read and send this phone's texts", settings.allowRemoteMessages, leading = { Icon(Icons.AutoMirrored.Rounded.Chat, null) }) { v -> update { it.copy(allowRemoteMessages = v) } } }
                    } else null,
                    { s -> SegmentedToggle(s, "Photos", "Browse and download this device's photos", settings.allowRemotePhotos, leading = { Icon(Icons.Rounded.PhotoLibrary, null) }) { v -> update { it.copy(allowRemotePhotos = v) } } },
                )

                SectionHeader("Device watch")
                Segments(
                    { s -> SegmentedToggle(s, "Low battery", "Alert when the other device drops to 15%", settings.watchLowBattery) { v -> update { it.copy(watchLowBattery = v) } } },
                    { s -> SegmentedToggle(s, "Fully charged", "Alert when the other device reaches 100%", settings.watchCharged) { v -> update { it.copy(watchCharged = v) } } },
                    { s -> SegmentedToggle(s, "Left behind", "Alert when the other device drops out of range unexpectedly", settings.watchLeftBehind) { v -> update { it.copy(watchLeftBehind = v) } } },
                )

                SectionHeader("Home screen widget")
                Segments(
                    { s ->
                        SegmentedListItem(
                            colors = segmentedColors(),
                            onClick = {
                                val mgr = context.getSystemService(AppWidgetManager::class.java)
                                val ok = mgr?.isRequestPinAppWidgetSupported == true &&
                                    mgr.requestPinAppWidget(ComponentName(context, KonnectWidgetReceiver::class.java), null, null)
                                if (!ok) app.connection.postMessage("Long-press your home screen → Widgets → Konnect")
                            },
                            shapes = s,
                            leadingContent = { Icon(Icons.Rounded.Widgets, null) },
                            supportingContent = { Text("Resize it from one cell to a full panel. Tap its gear to choose what it shows.") },
                        ) { Text("Add the Konnect widget") }
                    },
                )

                SectionHeader("Updates")
                UpdatesGroup(settings) { block -> update(block) }

                SectionHeader("Connection")
                Segments(
                    { s -> SegmentedToggle(s, "Wi-Fi", "Fast link on the same network (discovered automatically)", settings.wifiTransport) { v -> update { it.copy(wifiTransport = v) } } },
                    { s -> SegmentedToggle(s, "Bluetooth", "Works without Wi-Fi. Pair the devices in system Bluetooth settings first.", settings.bluetoothTransport) { v -> update { it.copy(bluetoothTransport = v) } } },
                )

                SectionHeader("Permissions")
                key(resumes) {
                    val nm = context.getSystemService(NotificationManager::class.java)
                    val pkg = Uri.parse("package:${context.packageName}")
                    Segments(
                        { s -> PermissionRow(s, "Show notifications", Notifications.canPost(context), Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) },
                        { s -> PermissionRow(s, "Notification access (share notifications)", NotificationMirrorService.isEnabled(context), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        { s -> PermissionRow(s, "Do Not Disturb access (silent mode, DND)", nm.isNotificationPolicyAccessGranted, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
                        { s -> PermissionRow(s, "Display over other apps (open panels and camera instantly)", Settings.canDrawOverlays(context), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)) },
                        { s -> PermissionRow(s, "Bluetooth & nearby devices", app.connection.bluetooth.hasPermission(), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) },
                        if (Permissions.hasTelephony(context)) {
                            { s -> RuntimePermissionRow(s, "Text messages & contacts (Messages)", Permissions.smsGranted(context), Permissions.SMS) { resumes++ } }
                        } else null,
                        if (Permissions.hasTelephony(context)) {
                            { s -> RuntimePermissionRow(s, "Phone (call alerts)", Permissions.callsGranted(context), Permissions.CALLS) { resumes++ } }
                        } else null,
                        { s -> RuntimePermissionRow(s, "Photos (share your gallery)", Permissions.photosGranted(context), Permissions.PHOTOS) { resumes++ } },
                    )
                }

                SectionHeader("Paired devices")
                if (paired.isEmpty()) Hint("None yet")
                Segments(
                    *paired.map { d ->
                        @Composable { s: androidx.compose.material3.ListItemShapes ->
                            SegmentedListItem(
                                colors = segmentedColors(),
                                shapes = s,
                                leadingContent = { DeviceAvatar(d.kind, size = 40.dp) },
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
                            ) { Text(d.name) }
                        }
                    }.toTypedArray()
                )

                SectionHeader("About")
                Hint(
                    "Konnect ${BuildConfig.VERSION_NAME} · " +
                        if (BuildConfig.FLAVOR == "direct") "Direct-control build: Wi-Fi and Bluetooth switch instantly."
                        else "Standard build: set up wireless ADB (Remote tab) for one-tap Wi-Fi and Bluetooth."
                )
                Hint("Everything travels directly between your devices, end-to-end encrypted (ECDH P-256 + AES-256-GCM). No cloud.")
                Spacer(Modifier.size(32.dp))
            }
        }
    }

    // Save name when leaving the screen.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (nameField.isNotBlank() && nameField != name) app.prefs.setDeviceName(nameField.trim())
    }
}

@Composable
private fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 4.dp),
)

@Composable
private fun UpdatesGroup(settings: SyncSettings, update: ((SyncSettings) -> SyncSettings) -> Unit) {
    val app = KonnectApp.instance
    val state by app.updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val busy = state is Updater.State.Checking || state is Updater.State.Downloading || state is Updater.State.Installing
    // Read once per composition: lambdas below may run outside composition (semantics, animations),
    // when the state has already moved on.
    val progress = (state as? Updater.State.Downloading)?.progress

    Segments(
        { s ->
            SegmentedListItem(
                colors = segmentedColors(),
                shapes = s,
                leadingContent = {
                    when (state) {
                        is Updater.State.Checking, is Updater.State.Installing, is Updater.State.Downloading ->
                            LoadingIndicator(Modifier.size(40.dp))
                        is Updater.State.Available -> Icon(Icons.Rounded.NewReleases, null, tint = MaterialTheme.colorScheme.primary)
                        is Updater.State.Failed -> Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                        else -> Icon(Icons.Rounded.SystemUpdate, null)
                    }
                },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when (val st = state) {
                                is Updater.State.Available ->
                                    st.notes.lineSequence().map { it.trim().trimStart('#', '-', '*', ' ') }
                                        .filter { it.isNotBlank() }.take(3).joinToString("\n").ifBlank { "Tap Install to update" }
                                is Updater.State.Failed -> st.message
                                else -> "Installed: ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}) · from GitHub Releases"
                            },
                            maxLines = 3,
                        )
                        AnimatedVisibility(progress != null) {
                            val p = progress ?: 1f
                            LinearWavyProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { scope.launch { app.updater.check(true) } }, enabled = !busy) { Text("Check now") }
                            if (state is Updater.State.Available) {
                                Button(onClick = { app.updater.installDownloaded() }) {
                                    Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                    Text("Install")
                                }
                            }
                        }
                    }
                },
            ) {
                Text(
                    when (val st = state) {
                        Updater.State.Idle -> "Konnect ${BuildConfig.VERSION_NAME}"
                        Updater.State.Checking -> "Checking for updates…"
                        is Updater.State.Downloading -> "Downloading update… ${(st.progress * 100).toInt()}%"
                        is Updater.State.UpToDate -> "You're up to date"
                        is Updater.State.Available -> "Konnect ${st.version} is ready"
                        Updater.State.Installing -> "Installing… Konnect will close and update"
                        is Updater.State.Failed -> "Couldn't update"
                    }
                )
            }
        },
        { s -> SegmentedToggle(s, "Check automatically", "Look for new versions about twice a day", settings.autoUpdateCheck) { v -> update { it.copy(autoUpdateCheck = v) } } },
        { s -> SegmentedToggle(s, "Include pre-releases", "Get beta builds before they're final", settings.includePrereleases) { v -> update { it.copy(includePrereleases = v) } } },
        { s ->
            val context = LocalContext.current
            SegmentedListItem(
                colors = segmentedColors(),
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Updater.REPO}/releases"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                shapes = s,
                trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
            ) { Text("Release notes") }
        },
    )
}

/** Asks for runtime [permissions]; if Android won't ask again, opens the app's settings. */
@Composable
private fun RuntimePermissionRow(
    shapes: androidx.compose.material3.ListItemShapes,
    title: String,
    granted: Boolean,
    permissions: Array<String>,
    onResult: () -> Unit,
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        onResult()
        if (result.isNotEmpty() && result.values.none { it }) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
    SegmentedListItem(
        colors = segmentedColors(),
        onClick = { launcher.launch(permissions) },
        shapes = shapes,
        enabled = !granted,
        supportingContent = { Text(if (granted) "Allowed" else "Tap to allow") },
        leadingContent = {
            Icon(
                if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        },
    ) { Text(title) }
}

@Composable
private fun PermissionRow(shapes: androidx.compose.material3.ListItemShapes, title: String, granted: Boolean, intent: Intent) {
    val context = LocalContext.current
    SegmentedListItem(
        colors = segmentedColors(),
        onClick = { runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        shapes = shapes,
        enabled = !granted,
        supportingContent = { Text(if (granted) "Allowed" else "Tap to allow") },
        leadingContent = {
            Icon(
                if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        },
    ) { Text(title) }
}
