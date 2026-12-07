package com.konnect.app.ui.screens

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DevicesOther
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.BuildConfig
import com.konnect.app.KonnectApp
import com.konnect.app.core.PairedDevice
import com.konnect.app.core.SyncSettings
import com.konnect.app.device.Permissions
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.service.Notifications
import com.konnect.app.ui.components.DeviceAvatar
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.components.SectionHeader
import com.konnect.app.ui.components.SegmentedToggle
import com.konnect.app.ui.components.Segments
import com.konnect.app.ui.components.icon
import com.konnect.app.ui.components.label
import com.konnect.app.ui.components.segmentedColors
import com.konnect.app.ui.widget.KonnectWidgetReceiver
import com.konnect.app.update.Updater
import kotlinx.coroutines.launch

private enum class RowTone { PRIMARY, SECONDARY, TERTIARY, ERROR }

/** A tonal squircle that holds a row's icon, like Pixel Settings. */
@Composable
private fun RowBadge(icon: ImageVector, tone: RowTone = RowTone.PRIMARY) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        RowTone.PRIMARY -> c.primaryContainer to c.onPrimaryContainer
        RowTone.SECONDARY -> c.secondaryContainer to c.onSecondaryContainer
        RowTone.TERTIARY -> c.tertiaryContainer to c.onTertiaryContainer
        RowTone.ERROR -> c.errorContainer to c.onErrorContainer
    }
    Surface(shape = RoundedCornerShape(14.dp), color = bg, contentColor = fg, modifier = Modifier.size(40.dp)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
    }
}

private fun badge(icon: ImageVector, tone: RowTone = RowTone.PRIMARY): @Composable () -> Unit = { RowBadge(icon, tone) }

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
    var forgetTarget by remember { mutableStateOf<PairedDevice?>(null) }

    fun update(block: (SyncSettings) -> SyncSettings) = app.prefs.updateSettings(block)

    val thisDevice: @Composable () -> Unit = {
        SectionHeader("This device")
        OutlinedTextField(
            value = nameField,
            onValueChange = { nameField = it },
            label = { Text("Name shown to your other device") },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(app.prefs.kind.icon(), null) },
            supportingText = { Text("${app.prefs.kind.label()} · saved when you leave this field") },
            trailingIcon = {
                if (nameField != name && nameField.isNotBlank()) {
                    IconButton(onClick = { app.prefs.setDeviceName(nameField.trim()) }) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Save name")
                    }
                }
            },
        )
    }
    val sync: @Composable () -> Unit = {
        SectionHeader("Sync")
        Segments(
            { s -> SegmentedToggle(s, "Clipboard sharing", "Copy on one device, paste on the other", settings.clipboard, leading = badge(Icons.Rounded.ContentPaste)) { v -> update { it.copy(clipboard = v) } } },
            { s ->
                SegmentedToggle(
                    s, "Send clipboard when Konnect opens", "Android only lets the app on screen read the clipboard",
                    settings.clipboardAutoSend, enabled = settings.clipboard, leading = badge(Icons.Rounded.ContentPasteGo),
                ) { v -> update { it.copy(clipboardAutoSend = v) } }
            },
            { s -> SegmentedToggle(s, "Notification sharing", "Mirror notifications in both directions", settings.notifications, leading = badge(Icons.Rounded.Notifications, RowTone.SECONDARY)) { v -> update { it.copy(notifications = v) } } },
            { s -> SegmentedToggle(s, "Allow quick controls", "Let the other device use quick controls on this one", settings.allowRemoteControl, leading = badge(Icons.Rounded.Tune, RowTone.TERTIARY)) { v -> update { it.copy(allowRemoteControl = v) } } },
            { s -> SegmentedToggle(s, "Receive files", "Save files the other device sends to Downloads/Konnect", settings.receiveFiles, leading = badge(Icons.Rounded.FileDownload, RowTone.SECONDARY)) { v -> update { it.copy(receiveFiles = v) } } },
            { s ->
                SegmentedToggle(s, "Now playing", "Share what's playing, and show what's playing on the other device", settings.nowPlaying, leading = badge(Icons.Rounded.MusicNote, RowTone.TERTIARY)) { v ->
                    update { it.copy(nowPlaying = v) }
                    if (v && app.connection.peerSupports(3)) app.nowPlayingHost.onConnected()
                }
            },
            if (Permissions.hasTelephony(context)) {
                { s -> SegmentedToggle(s, "Call alerts", "Show incoming calls on the other device", settings.shareCalls, leading = badge(Icons.Rounded.Call)) { v -> update { it.copy(shareCalls = v) } } }
            } else null,
        )
    }
    val remote: @Composable () -> Unit = {
        SectionHeader("Remote access")
        Hint("Lets the other device do these without asking each time. Screen and terminal also need wireless ADB (Remote tab).")
        Segments(
            { s -> SegmentedToggle(s, "Terminal", "Run shell commands on this device", settings.allowRemoteShell, leading = badge(Icons.Rounded.Terminal, RowTone.TERTIARY)) { v -> update { it.copy(allowRemoteShell = v) } } },
            { s -> SegmentedToggle(s, "Screen", "View and control this screen", settings.allowRemoteScreen, leading = badge(Icons.Rounded.ScreenShare)) { v -> update { it.copy(allowRemoteScreen = v) } } },
            { s -> SegmentedToggle(s, "Camera", "Use this device's camera", settings.allowRemoteCamera, leading = badge(Icons.Rounded.Videocam, RowTone.TERTIARY)) { v -> update { it.copy(allowRemoteCamera = v) } } },
            if (Permissions.hasTelephony(context)) {
                { s -> SegmentedToggle(s, "Messages", "Read and send this phone's texts", settings.allowRemoteMessages, leading = badge(Icons.AutoMirrored.Rounded.Chat, RowTone.SECONDARY)) { v -> update { it.copy(allowRemoteMessages = v) } } }
            } else null,
            { s -> SegmentedToggle(s, "Photos", "Browse and download this device's photos", settings.allowRemotePhotos, leading = badge(Icons.Rounded.PhotoLibrary, RowTone.SECONDARY)) { v -> update { it.copy(allowRemotePhotos = v) } } },
        )
    }
    val watch: @Composable () -> Unit = {
        SectionHeader("Device watch")
        Segments(
            { s -> SegmentedToggle(s, "Low battery", "Alert when the other device drops to 15%", settings.watchLowBattery, leading = badge(Icons.Rounded.BatteryAlert, RowTone.ERROR)) { v -> update { it.copy(watchLowBattery = v) } } },
            { s -> SegmentedToggle(s, "Fully charged", "Alert when the other device reaches 100%", settings.watchCharged, leading = badge(Icons.Rounded.BatteryChargingFull)) { v -> update { it.copy(watchCharged = v) } } },
            { s -> SegmentedToggle(s, "Left behind", "Alert when the other device drops out of range unexpectedly", settings.watchLeftBehind, leading = badge(Icons.Rounded.LinkOff, RowTone.TERTIARY)) { v -> update { it.copy(watchLeftBehind = v) } } },
        )
    }
    val widget: @Composable () -> Unit = {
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
                    leadingContent = { RowBadge(Icons.Rounded.Widgets, RowTone.PRIMARY) },
                    trailingContent = { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary) },
                    supportingContent = { Text("Resize it from one cell to a full panel. Tap its gear to choose what it shows.") },
                ) { Text("Add the Konnect widget") }
            },
        )
    }
    val connection: @Composable () -> Unit = {
        SectionHeader("Connection")
        Segments(
            { s -> SegmentedToggle(s, "Wi-Fi", "Fast link on the same network (discovered automatically)", settings.wifiTransport, leading = badge(Icons.Rounded.Wifi)) { v -> update { it.copy(wifiTransport = v) } } },
            { s -> SegmentedToggle(s, "Bluetooth", "Works without Wi-Fi. Pair the devices in system Bluetooth settings first.", settings.bluetoothTransport, leading = badge(Icons.Rounded.Bluetooth, RowTone.SECONDARY)) { v -> update { it.copy(bluetoothTransport = v) } } },
        )
    }
    val permissions: @Composable () -> Unit = {
        SectionHeader("Permissions")
        key(resumes) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val pkg = Uri.parse("package:${context.packageName}")
            Segments(
                { s -> PermissionRow(s, Icons.Rounded.Notifications, "Show notifications", Notifications.canPost(context), Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) },
                { s -> PermissionRow(s, Icons.Rounded.NotificationsActive, "Notification access (share notifications)", NotificationMirrorService.isEnabled(context), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                { s -> PermissionRow(s, Icons.Rounded.DoNotDisturbOn, "Do Not Disturb access (silent mode, DND)", nm.isNotificationPolicyAccessGranted, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
                { s -> PermissionRow(s, Icons.Rounded.Layers, "Display over other apps (open panels and camera instantly)", Settings.canDrawOverlays(context), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)) },
                { s -> PermissionRow(s, Icons.Rounded.Bluetooth, "Bluetooth & nearby devices", app.connection.bluetooth.hasPermission(), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) },
                if (Permissions.hasTelephony(context)) {
                    { s -> RuntimePermissionRow(s, Icons.Rounded.Sms, "Text messages & contacts (Messages)", Permissions.smsGranted(context), Permissions.SMS) { resumes++ } }
                } else null,
                if (Permissions.hasTelephony(context)) {
                    { s -> RuntimePermissionRow(s, Icons.Rounded.Call, "Phone (call alerts)", Permissions.callsGranted(context), Permissions.CALLS) { resumes++ } }
                } else null,
                { s -> RuntimePermissionRow(s, Icons.Rounded.PhotoLibrary, "Photos (share your gallery)", Permissions.photosGranted(context), Permissions.PHOTOS) { resumes++ } },
            )
        }
    }
    val pairedSection: @Composable () -> Unit = {
        SectionHeader("Paired devices")
        if (paired.isEmpty()) {
            Segments(
                { s ->
                    SegmentedListItem(
                        colors = segmentedColors(), shapes = s, onClick = {},
                        leadingContent = { RowBadge(Icons.Rounded.DevicesOther, RowTone.SECONDARY) },
                        supportingContent = { Text("Pair a device from the Devices tab") },
                    ) { Text("No paired devices yet") }
                },
            )
        }
        Segments(
            *paired.map { d ->
                @Composable { s: ListItemShapes ->
                    SegmentedListItem(
                        colors = segmentedColors(),
                        shapes = s,
                        onClick = {},
                        leadingContent = { DeviceAvatar(d.kind, size = 44.dp) },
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
                            IconButton(onClick = { forgetTarget = d }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Forget ${d.name}", tint = MaterialTheme.colorScheme.error)
                            }
                        },
                    ) { Text(d.name) }
                }
            }.toTypedArray()
        )
    }
    val about: @Composable () -> Unit = {
        SectionHeader("About")
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                Surface(shape = MaterialShapes.Clover4Leaf.toShape(), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onTertiaryContainer) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text("Konnect ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (BuildConfig.FLAVOR == "direct") "Direct-control build: Wi-Fi and Bluetooth switch instantly."
                        else "Standard build: set up wireless ADB (Remote tab) for one-tap Wi-Fi and Bluetooth.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Everything travels directly between your devices, end-to-end encrypted (ECDH P-256 + AES-256-GCM). No cloud.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    ScreenScaffold("Settings", "Konnect ${BuildConfig.VERSION_NAME}") { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 720.dp
            val scroll = rememberScrollState()
            if (!wide) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    thisDevice()
                    UpdatesHero { b -> update(b) }
                    sync(); remote(); watch(); widget(); connection(); permissions(); pairedSection(); about()
                    Spacer(Modifier.size(32.dp))
                }
            } else {
                Row(
                    Modifier.widthIn(max = 1100.dp).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        thisDevice(); sync(); watch(); connection(); widget(); Spacer(Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        UpdatesHero { b -> update(b) }
                        remote(); permissions(); pairedSection(); about(); Spacer(Modifier.size(32.dp))
                    }
                }
            }
        }
    }

    forgetTarget?.let { d ->
        AlertDialog(
            onDismissRequest = { forgetTarget = null },
            icon = { Icon(Icons.Rounded.Delete, null) },
            title = { Text("Forget ${d.name}?") },
            text = { Text("You'll need to pair it again to connect.") },
            confirmButton = { TextButton(onClick = { app.connection.forget(d.deviceId); forgetTarget = null }) { Text("Forget") } },
            dismissButton = { TextButton(onClick = { forgetTarget = null }) { Text("Cancel") } },
        )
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

/** The update card as a hero: version, status, wavy progress and the main action, then its options. */
@Composable
private fun UpdatesHero(update: ((SyncSettings) -> SyncSettings) -> Unit) {
    val app = KonnectApp.instance
    val settings by app.prefs.settings.collectAsStateWithLifecycle()
    val state by app.updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val busy = state is Updater.State.Checking || state is Updater.State.Downloading || state is Updater.State.Installing
    // Read once per composition: lambdas below may run outside composition, when the state has moved on.
    val progress = (state as? Updater.State.Downloading)?.progress
    val c = MaterialTheme.colorScheme
    val failed = state is Updater.State.Failed
    val available = state is Updater.State.Available
    val container = when { failed -> c.errorContainer; available -> c.tertiaryContainer; else -> c.primaryContainer }
    val onContainer = when { failed -> c.onErrorContainer; available -> c.onTertiaryContainer; else -> c.onPrimaryContainer }
    SectionHeader("Updates")
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(
                    shape = (if (available) MaterialShapes.Sunny else MaterialShapes.Cookie9Sided).toShape(),
                    color = onContainer, contentColor = container, modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when (state) {
                            is Updater.State.Checking, is Updater.State.Installing, is Updater.State.Downloading ->
                                LoadingIndicator(Modifier.size(40.dp), color = container)
                            is Updater.State.Available -> Icon(Icons.Rounded.NewReleases, null, Modifier.size(28.dp))
                            is Updater.State.Failed -> Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(28.dp))
                            else -> Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(28.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        when (val st = state) {
                            Updater.State.Idle -> "Konnect ${BuildConfig.VERSION_NAME}"
                            Updater.State.Checking -> "Checking for updates…"
                            is Updater.State.Downloading -> "Downloading update… ${(st.progress * 100).toInt()}%"
                            is Updater.State.UpToDate -> "You're up to date"
                            is Updater.State.Available -> "Konnect ${st.version} is ready"
                            Updater.State.Installing -> "Installing… Konnect will close and update"
                            is Updater.State.Failed -> "Couldn't update"
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        "Installed ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR})",
                        style = MaterialTheme.typography.bodySmall, color = onContainer.copy(alpha = 0.75f),
                    )
                }
            }
            when (val st = state) {
                is Updater.State.Available -> Text(
                    st.notes.lineSequence().map { it.trim().trimStart('#', '-', '*', ' ') }
                        .filter { it.isNotBlank() }.take(3).joinToString("\n").ifBlank { "Tap Install to update" },
                    style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                is Updater.State.Failed -> Text(st.message, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                else -> Text("Updates come from GitHub Releases.", style = MaterialTheme.typography.bodyMedium, color = onContainer.copy(alpha = 0.75f))
            }
            AnimatedVisibility(progress != null) {
                val p = progress ?: 1f
                LinearWavyProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = onContainer, trackColor = onContainer.copy(alpha = 0.2f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (available) {
                    Button(
                        onClick = { app.updater.installDownloaded() },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(containerColor = onContainer, contentColor = container),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Install")
                    }
                }
                OutlinedButton(
                    onClick = { scope.launch { app.updater.check(true) } }, enabled = !busy, shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = onContainer),
                ) { Text("Check now") }
            }
        }
    }
    Segments(
        { s -> SegmentedToggle(s, "Check automatically", "Look for new versions about twice a day", settings.autoUpdateCheck, leading = badge(Icons.Rounded.Autorenew)) { v -> update { it.copy(autoUpdateCheck = v) } } },
        { s -> SegmentedToggle(s, "Include pre-releases", "Get beta builds before they're final", settings.includePrereleases, leading = badge(Icons.Rounded.Science, RowTone.TERTIARY)) { v -> update { it.copy(includePrereleases = v) } } },
        { s ->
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
                leadingContent = { RowBadge(Icons.Rounded.Description, RowTone.SECONDARY) },
                trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
            ) { Text("Release notes") }
        },
    )
}

@Composable
private fun StatusChip(granted: Boolean) {
    val c = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (granted) c.primaryContainer else c.errorContainer,
        contentColor = if (granted) c.onPrimaryContainer else c.onErrorContainer,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (granted) Icons.Rounded.Check else Icons.Rounded.PriorityHigh, null, Modifier.size(14.dp))
            Text(if (granted) "Allowed" else "Allow", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Asks for runtime [permissions]; if Android won't ask again, opens the app's settings. */
@Composable
private fun RuntimePermissionRow(
    shapes: ListItemShapes,
    icon: ImageVector,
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
        leadingContent = { RowBadge(icon, if (granted) RowTone.PRIMARY else RowTone.ERROR) },
        trailingContent = { StatusChip(granted) },
        modifier = Modifier.semantics { contentDescription = "$title, ${if (granted) "allowed" else "not allowed"}" },
    ) { Text(title) }
}

@Composable
private fun PermissionRow(shapes: ListItemShapes, icon: ImageVector, title: String, granted: Boolean, intent: Intent) {
    val context = LocalContext.current
    SegmentedListItem(
        colors = segmentedColors(),
        onClick = { runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        shapes = shapes,
        enabled = !granted,
        leadingContent = { RowBadge(icon, if (granted) RowTone.PRIMARY else RowTone.ERROR) },
        trailingContent = { StatusChip(granted) },
        modifier = Modifier.semantics { contentDescription = "$title, ${if (granted) "allowed" else "not allowed"}" },
    ) { Text(title) }
}
