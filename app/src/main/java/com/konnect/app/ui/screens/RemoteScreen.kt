package com.konnect.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.graphics.graphicsLayer
import com.konnect.app.ui.components.ScreenScaffold
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.konnect.app.core.DeviceKind
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.adb.AdbState
import com.konnect.app.core.LinkState
import com.konnect.app.core.Packet
import com.konnect.app.core.ScreenInputType
import com.konnect.app.ui.components.SectionHeader
import kotlinx.coroutines.launch

private enum class RemoteView { HOME, SCREEN, CAMERA, TERMINAL, PHOTOS }

@Composable
fun RemoteScreen() {
    var view by rememberSaveable { mutableStateOf(RemoteView.HOME) }
    BackHandler(view != RemoteView.HOME) { view = RemoteView.HOME }
    when (view) {
        RemoteView.HOME -> RemoteHome { view = it }
        RemoteView.SCREEN -> ScreenViewer { view = RemoteView.HOME }
        RemoteView.CAMERA -> CameraViewer { view = RemoteView.HOME }
        RemoteView.TERMINAL -> TerminalView { view = RemoteView.HOME }
        RemoteView.PHOTOS -> PhotosScreen { view = RemoteView.HOME }
    }
}

// ---------------------------------------------------------------------------------------------
// Home: features + ADB setup
// ---------------------------------------------------------------------------------------------

@Composable
private fun RemoteHome(open: (RemoteView) -> Unit) {
    val app = KonnectApp.instance
    val state by app.connection.state.collectAsStateWithLifecycle()
    val remote by app.connection.remoteStatus.collectAsStateWithLifecycle()
    val peer = (state as? LinkState.Connected)?.name
    val connected = state as? LinkState.Connected
    val peerAdb = remote?.adbConnected == true
    val hasPhotos = connected != null && connected.revision >= 3 && remote?.caps?.telephony == true

    val features: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureCard(
                Icons.Rounded.ScreenShare, "Screen", if (peerAdb) "View & control ${peer ?: "it"} from here" else "Needs ADB on ${peer ?: "it"}",
                MaterialShapes.Cookie9Sided, enabled = peer != null, modifier = Modifier.fillMaxWidth(),
                tone = CardTone.PRIMARY, hero = true,
            ) { open(RemoteView.SCREEN) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                FeatureCard(
                    Icons.Rounded.Videocam, "Camera", if (remote?.caps?.camera == false) "No camera" else "Live view & photos",
                    MaterialShapes.Sunny, enabled = peer != null, modifier = Modifier.weight(1f).fillMaxHeight(),
                    tone = CardTone.TERTIARY,
                ) { open(RemoteView.CAMERA) }
                if (hasPhotos) {
                    FeatureCard(
                        Icons.Rounded.PhotoLibrary, "Photos",
                        if (remote?.caps?.gallery == true) "Browse & download" else "Allow photos on $peer first",
                        MaterialShapes.Clover4Leaf, enabled = true, modifier = Modifier.weight(1f).fillMaxHeight(),
                        tone = CardTone.SECONDARY,
                    ) { open(RemoteView.PHOTOS) }
                } else {
                    FeatureCard(
                        Icons.Rounded.Terminal, "Terminal", "ADB shell on either device",
                        MaterialShapes.Pill, enabled = true, modifier = Modifier.weight(1f).fillMaxHeight(),
                        tone = CardTone.NEUTRAL,
                    ) { open(RemoteView.TERMINAL) }
                }
            }
            if (hasPhotos) {
                FeatureCard(
                    Icons.Rounded.Terminal, "Terminal", "Run ADB shell commands on either device",
                    MaterialShapes.Pill, enabled = true, modifier = Modifier.fillMaxWidth(),
                    tone = CardTone.NEUTRAL, hero = true,
                ) { open(RemoteView.TERMINAL) }
            }
        }
    }
    val adb: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("ADB on this device")
            SelfAdbCard()
            // A Chromebook's ADB isn't reachable over the network, so only offer this towards phones.
            if (peer != null && connected?.kind != DeviceKind.CHROMEBOOK) {
                SectionHeader("Direct wireless ADB to $peer")
                DirectAdbCard(peer)
            }
        }
    }

    ScreenScaffold("Remote", peer?.let { "Control $it" } ?: "Connect a device to use remote features") { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val wide = maxWidth >= 720.dp
            if (wide) {
                Row(
                    Modifier.widthIn(max = 1100.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(Modifier.weight(1f)) { features(); Spacer(Modifier.size(24.dp)) }
                    Column(Modifier.weight(1f)) { adb(); Spacer(Modifier.size(24.dp)) }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    features()
                    adb()
                    Spacer(Modifier.size(24.dp))
                }
            }
        }
    }
}

private enum class CardTone { PRIMARY, SECONDARY, TERTIARY, NEUTRAL }

/**
 * A big expressive card: its corners tighten while pressed, its badge spins and squishes a little.
 * [hero] lays it out horizontally with a larger badge.
 */
@Composable
private fun FeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: androidx.graphics.shapes.RoundedPolygon,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    tone: CardTone = CardTone.SECONDARY,
    hero: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content, badge, onBadge) = when (tone) {
        CardTone.PRIMARY -> listOf(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary, scheme.onPrimary)
        CardTone.TERTIARY -> listOf(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary, scheme.onTertiary)
        CardTone.SECONDARY -> listOf(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary, scheme.onSecondary)
        CardTone.NEUTRAL -> listOf(scheme.surfaceContainerHigh, scheme.onSurface, scheme.inverseSurface, scheme.inverseOnSurface)
    }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 16.dp else 32.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
    val spin by animateFloatAsState(if (pressed) 45f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "spin")
    val scale by animateFloatAsState(if (pressed) 1.12f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "scale")
    val badgeSize = if (hero) 68.dp else 56.dp
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        colors = CardDefaults.cardColors(
            containerColor = container, contentColor = content,
            disabledContainerColor = scheme.surfaceContainerHigh, disabledContentColor = scheme.onSurface.copy(alpha = 0.5f),
        ),
        interactionSource = interaction,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$title. $subtitle" },
    ) {
        val badgeContent: @Composable () -> Unit = {
            Surface(
                shape = shape.toShape(), color = if (enabled) badge else scheme.onSurface.copy(alpha = 0.12f),
                modifier = Modifier.size(badgeSize).graphicsLayer { rotationZ = spin; scaleX = scale; scaleY = scale },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = if (enabled) onBadge else content, modifier = Modifier.size(if (hero) 32.dp else 28.dp).graphicsLayer { rotationZ = -spin })
                }
            }
        }
        val texts: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = if (hero) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.titleLargeEmphasized)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (hero) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                badgeContent()
                texts(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = content.copy(alpha = 0.7f))
            }
        } else {
            Column(Modifier.padding(18.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                badgeContent()
                texts(Modifier)
            }
        }
    }
}

/** A small shaped dot + label showing a connection state. */
@Composable
private fun StatusPill(text: String, color: Color, onColor: Color, loading: Boolean = false) {
    Surface(shape = CircleShape, color = color, contentColor = onColor) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (loading) LoadingIndicator(Modifier.size(18.dp), color = onColor)
            else Box(Modifier.size(10.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(onColor))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private class ActionItem(val label: String, val enabled: Boolean = true, val onClick: () -> Unit, val content: @Composable () -> Unit)

/** Connected expressive actions that collapse into an overflow menu when they don't fit. */
@Composable
private fun ActionGroup(vararg items: ActionItem) {
    ButtonGroup(overflowIndicator = { s -> ButtonGroupDefaults.OverflowIndicator(s) }) {
        items.forEach { item ->
            customItem(
                buttonGroupContent = { item.content() },
                menuContent = { st ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(item.label) }, enabled = item.enabled,
                        onClick = { item.onClick(); st.dismiss() },
                    )
                },
            )
        }
    }
}

@Composable
private fun SelfAdbCard() {
    val app = KonnectApp.instance
    val adb = app.adb
    val state by adb.self.state.collectAsStateWithLifecycle()
    val pairing by adb.pairingStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showManual by rememberSaveable { mutableStateOf(false) }
    var port by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!adb.selfSupported) {
                Text("Not available here", style = MaterialTheme.typography.titleMedium)
                Text(
                    "In-app ADB uses Android's Wireless debugging (Android 11+ phones and tablets). Android apps on " +
                        "ChromeOS can't reach the Chromebook's own ADB, but this Chromebook can still control your " +
                        "phone: set up ADB on the phone, or use Direct wireless ADB below.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }
            val sc = MaterialTheme.colorScheme
            val (title, colors) = when (val s = state) {
                is AdbState.Connected -> "Connected · port ${s.port}" to (sc.primaryContainer to sc.onPrimaryContainer)
                AdbState.Connecting -> "Connecting…" to (sc.tertiaryContainer to sc.onTertiaryContainer)
                is AdbState.Failed -> s.message to (sc.errorContainer to sc.onErrorContainer)
                AdbState.Disconnected -> (if (app.prefs.adbPaired) "Paired, not connected" else "Not set up") to (sc.surfaceContainerHighest to sc.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialShapes.Cookie9Sided.toShape(), color = colors.first, contentColor = colors.second, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state == AdbState.Connecting) LoadingIndicator(Modifier.size(36.dp), color = colors.second)
                        else Icon(Icons.Rounded.Adb, null)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Wireless debugging", style = MaterialTheme.typography.titleMedium)
                    StatusPill(title, colors.first, colors.second)
                }
            }
            Text(
                "With ADB, Konnect can switch Wi-Fi, Bluetooth, mobile data and airplane mode directly, lock the " +
                    "screen and let your other device view and control this screen. Nothing leaves your devices.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            pairing?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            val items = buildList {
                if (state !is AdbState.Connected) {
                    val pairLabel = if (app.prefs.adbPaired) "Pair again" else "Pair"
                    add(ActionItem(pairLabel, onClick = { adb.startPairingFlow() }) {
                        Button(onClick = { adb.startPairingFlow() }, shapes = ButtonDefaults.shapes()) { Text(pairLabel) }
                    })
                    if (app.prefs.adbPaired) add(ActionItem("Connect", onClick = { scope.launch { adb.connectSelf() } }) {
                        FilledTonalButton(onClick = { scope.launch { adb.connectSelf() } }, shapes = ButtonDefaults.shapes()) { Text("Connect") }
                    })
                } else {
                    add(ActionItem("Disconnect", onClick = { scope.launch { adb.self.disconnect() } }) {
                        FilledTonalButton(onClick = { scope.launch { adb.self.disconnect() } }, shapes = ButtonDefaults.shapes()) { Text("Disconnect") }
                    })
                    add(ActionItem("Forget", onClick = { scope.launch { adb.forgetSelf() } }) {
                        OutlinedButton(onClick = { scope.launch { adb.forgetSelf() } }, shapes = ButtonDefaults.shapes()) { Text("Forget") }
                    })
                }
                add(ActionItem(if (showManual) "Hide code entry" else "Enter code", onClick = { showManual = !showManual }) {
                    TextButton(onClick = { showManual = !showManual }, shapes = ButtonDefaults.shapes()) { Text(if (showManual) "Hide code entry" else "Enter code") }
                })
            }
            ActionGroup(*items.toTypedArray())
            AnimatedVisibility(showManual) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Wireless debugging → Pair device with pairing code shows \"IP address & Port\" and a code. " +
                        "Enter the port number (after the colon) and the code. Switching apps closes that dialog, so " +
                        "use split screen, or tap Pair and type the code in the pop-up notification instead.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        code, { code = it.filter(Char::isDigit) }, label = { Text("Code") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = port.isNotBlank() && code.length >= 6,
                        onClick = { scope.launch { adb.pairSelf(port.toInt(), code) } },
                    ) { Text("Pair") }
                }
            } }
        }
    }
}

@Composable
private fun DirectAdbCard(peer: String) {
    val app = KonnectApp.instance
    val other by app.adb.other.collectAsStateWithLifecycle()
    val otherState = other?.state?.collectAsStateWithLifecycle()?.value
    val scope = rememberCoroutineScope()
    val paired by app.prefs.paired.collectAsStateWithLifecycle()
    val suggestedHost = paired.firstOrNull { it.name == peer }?.lastHost.orEmpty()
    var host by rememberSaveable { mutableStateOf(suggestedHost) }
    var pairPort by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var connectPort by rememberSaveable { mutableStateOf("") }
    var finding by remember { mutableStateOf(false) }
    var findResult by remember { mutableStateOf<String?>(null) }

    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Connect this device's ADB straight to $peer's Wireless debugging (like `adb connect`). " +
                    "Usually not needed: the Terminal can already run commands on $peer through Konnect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val sc = MaterialTheme.colorScheme
            when (otherState) {
                is AdbState.Connected -> StatusPill("Connected to ${otherState.host}:${otherState.port}", sc.primaryContainer, sc.onPrimaryContainer)
                is AdbState.Failed -> StatusPill(otherState.message, sc.errorContainer, sc.onErrorContainer)
                AdbState.Connecting -> StatusPill("Connecting…", sc.tertiaryContainer, sc.onTertiaryContainer, loading = true)
                else -> Unit
            }
            Text(
                "On $peer: Developer options → Wireless debugging → Pair device with pairing code. Keep that dialog " +
                    "open, then tap Find ports here (or type the numbers it shows).",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    enabled = !finding,
                    onClick = {
                        finding = true
                        findResult = null
                        scope.launch {
                            val found = app.adb.findPeerPorts(host.ifBlank { null })
                            found.host?.let { if (host.isBlank()) host = it }
                            found.pairPort?.let { pairPort = it.toString() }
                            found.connectPort?.let { connectPort = it.toString() }
                            findResult = when {
                                found.pairPort != null && found.connectPort != null -> "Found both ports. Type the code and tap Pair & connect."
                                found.connectPort != null -> "Found Wireless debugging, but not the pairing dialog. Already paired? Tap Connect."
                                found.pairPort != null -> "Found the pairing dialog. Type the code and tap Pair & connect."
                                else -> "Nothing found. Check Wireless debugging is on and both are on the same Wi-Fi, or type the ports."
                            }
                            finding = false
                        }
                    },
                ) {
                    if (finding) LoadingIndicator(Modifier.size(20.dp)) else Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(if (finding) "Searching…" else "Find ports")
                }
            }
            findResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            OutlinedTextField(host, { host = it.trim() }, label = { Text("$peer's IP address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(pairPort, { pairPort = it.filter(Char::isDigit) }, label = { Text("Pairing port") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(code, { code = it.filter(Char::isDigit) }, label = { Text("Pairing code") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(
                connectPort, { connectPort = it.filter(Char::isDigit) },
                label = { Text("Connect port (blank = find automatically)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = host.isNotBlank() && otherState !is AdbState.Connecting,
                    onClick = {
                        scope.launch {
                            app.adb.connectOther(host, connectPort.toIntOrNull(), pairPort.toIntOrNull(), code.ifBlank { null })
                                .onFailure { app.connection.postMessage("Direct ADB: ${it.message}") }
                                .onSuccess { app.connection.postMessage("Connected to $peer's ADB") }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Lan, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(if (pairPort.isNotBlank()) "Pair & connect" else "Connect")
                }
                if (other != null) OutlinedButton(onClick = { app.adb.disconnectOther() }, shapes = ButtonDefaults.shapes()) { Text("Disconnect") }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Screen viewer
// ---------------------------------------------------------------------------------------------

@Composable
private fun ScreenViewer(close: () -> Unit) {
    val app = KonnectApp.instance
    val viewer = app.remoteViewer
    val frame by viewer.screen.collectAsStateWithLifecycle()
    val active by viewer.screenActive.collectAsStateWithLifecycle()
    val state by app.connection.state.collectAsStateWithLifecycle()
    val peer = (state as? LinkState.Connected)?.name ?: "the other device"
    var text by rememberSaveable { mutableStateOf("") }
    var keyboard by rememberSaveable { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        viewer.startScreen()
        onDispose { viewer.stopScreen() }
    }

    fun key(k: String) = viewer.input(Packet.ScreenInput(ScreenInputType.KEY, key = k))

    ViewerScaffold("$peer's screen", close) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val f = frame
            if (f == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingIndicator(Modifier.size(64.dp), color = MaterialTheme.colorScheme.inversePrimary)
                    Text(if (active) "Waiting for $peer…" else "Not sharing", color = Color.White)
                }
            } else {
                var size by remember { mutableStateOf(IntSize.Zero) }
                Image(
                    f.image, contentDescription = "$peer's screen", contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .aspectRatio(f.image.width.toFloat() / f.image.height)
                        .onSizeChanged { size = it }
                        .pointerInput(f.image.width, f.image.height) {
                            detectTapGestures(
                                onTap = { o -> viewer.input(Packet.ScreenInput(ScreenInputType.TAP, o.x / size.width, o.y / size.height)) },
                                onLongPress = { o -> viewer.input(Packet.ScreenInput(ScreenInputType.LONG_PRESS, o.x / size.width, o.y / size.height)) },
                            )
                        }
                        .pointerInput(f.image.width, f.image.height) {
                            var start = Offset.Zero
                            var end = Offset.Zero
                            var t0 = 0L
                            detectDragGestures(
                                onDragStart = { start = it; end = it; t0 = System.currentTimeMillis() },
                                onDrag = { change, _ -> end = change.position },
                                onDragEnd = {
                                    viewer.input(
                                        Packet.ScreenInput(
                                            ScreenInputType.SWIPE,
                                            start.x / size.width, start.y / size.height, end.x / size.width, end.y / size.height,
                                            durationMs = (System.currentTimeMillis() - t0).toInt(),
                                        )
                                    )
                                },
                            )
                        },
                )
            }
        }
        AnimatedVisibility(keyboard) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { text = it }, placeholder = { Text("Type on $peer") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        viewer.input(Packet.ScreenInput(ScreenInputType.TEXT, text = text)); text = ""
                    }),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { viewer.input(Packet.ScreenInput(ScreenInputType.TEXT, text = text)); text = "" },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.AutoMirrored.Rounded.Send, "Send text") }
            }
        }
        // Expressive floating toolbar for navigation keys; the FAB opens the keyboard row.
        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = { keyboard = !keyboard }) {
                    Icon(if (keyboard) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard, "Type text")
                }
            },
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        ) {
            IconButton(onClick = { key("BACK") }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            IconButton(onClick = { key("HOME") }) { Icon(Icons.Rounded.Home, "Home") }
            IconButton(onClick = { key("APP_SWITCH") }) { Icon(Icons.Rounded.CropSquare, "Recents") }
            IconButton(onClick = { key("VOLUME_DOWN") }) { Icon(Icons.AutoMirrored.Rounded.VolumeDown, "Volume down") }
            IconButton(onClick = { key("VOLUME_UP") }) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Volume up") }
            IconButton(onClick = { key("POWER") }) { Icon(Icons.Rounded.PowerSettingsNew, "Power") }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Camera viewer
// ---------------------------------------------------------------------------------------------

@Composable
private fun CameraViewer(close: () -> Unit) {
    val app = KonnectApp.instance
    val viewer = app.remoteViewer
    val frame by viewer.camera.collectAsStateWithLifecycle()
    val photo by viewer.lastPhoto.collectAsStateWithLifecycle()
    val active by viewer.cameraActive.collectAsStateWithLifecycle()
    val state by app.connection.state.collectAsStateWithLifecycle()
    val peer = (state as? LinkState.Connected)?.name ?: "the other device"
    var front by rememberSaveable { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        viewer.startCamera(front)
        onDispose { viewer.stopCamera() }
    }

    ViewerScaffold("$peer's camera", close) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val f = frame
            if (f == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoadingIndicator(Modifier.size(64.dp), color = MaterialTheme.colorScheme.inversePrimary)
                    Text(if (active) "Starting $peer's camera…" else "Camera stopped", color = Color.White)
                    if (!active) Button(onClick = { viewer.startCamera(front) }) { Text("Try again") }
                }
            } else {
                Image(f, "$peer's camera", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            photo?.let {
                Image(
                    it, "Last photo", contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).size(72.dp).clip(RoundedCornerShape(18.dp)),
                )
            }
        }
        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = { viewer.takePhoto() },
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                ) { Icon(Icons.Rounded.PhotoCamera, "Take photo", Modifier.size(28.dp)) }
            },
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        ) {
            IconButton(onClick = { front = !front; viewer.startCamera(front) }) { Icon(Icons.Rounded.Cameraswitch, "Switch camera") }
            IconButton(onClick = { close() }) { Icon(Icons.Rounded.Close, "Stop") }
        }
        Text(
            "Photos are saved to Pictures/Konnect on this device. $peer shows that its camera is being shared.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Terminal
// ---------------------------------------------------------------------------------------------

private data class TermLine(val text: String, val kind: Int) // 0 = command, 1 = output, 2 = error

@Composable
private fun TerminalView(close: () -> Unit) {
    val app = KonnectApp.instance
    val state by app.connection.state.collectAsStateWithLifecycle()
    val other by app.adb.other.collectAsStateWithLifecycle()
    val peer = (state as? LinkState.Connected)?.name
    var target by rememberSaveable { mutableStateOf(if (app.adb.selfSupported) 0 else 1) } // 0 self, 1 peer via Konnect, 2 direct
    var command by rememberSaveable { mutableStateOf("") }
    val lines = remember { mutableStateListOf<TermLine>() }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()

    fun run(cmd: String) {
        if (cmd.isBlank() || running) return
        val where = when (target) { 0 -> "this device"; 1 -> peer ?: "other"; else -> other?.label ?: "direct" }
        lines += TermLine("[$where] $ $cmd", 0)
        running = true
        scope.launch {
            val r = when (target) {
                0 -> runCatching { app.adb.self.shell(cmd, 60_000) }.getOrElse { com.konnect.app.adb.ShellResult(it.message ?: "ADB not connected", -1) }
                1 -> app.remoteViewer.runRemoteShell(cmd)
                else -> other?.let { c -> runCatching { c.shell(cmd, 60_000) }.getOrElse { com.konnect.app.adb.ShellResult(it.message ?: "Failed", -1) } }
                    ?: com.konnect.app.adb.ShellResult("Direct ADB isn't connected", -1)
            }
            if (r.output.isNotEmpty()) lines += TermLine(r.output.take(20_000), if (r.ok) 1 else 2)
            if (!r.ok) lines += TermLine("exit ${r.exitCode}", 2)
            running = false
            list.animateScrollToItem(maxOf(0, lines.size - 1))
        }
    }

    ViewerScaffold("Terminal", close) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            val options = buildList {
                add(0 to "This device")
                if (peer != null) add(1 to peer)
                if (other != null) add(2 to "Direct ADB")
            }
            options.forEachIndexed { i, (id, label) ->
                ToggleButton(
                    checked = target == id,
                    onCheckedChange = { target = id },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        // The console: always dark, like a real terminal, whatever the app theme.
        val consoleBg = Color(0xFF14171C)
        Surface(
            color = consoleBg,
            contentColor = Color(0xFFE3E7EE),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1D2128)).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Terminal, null, Modifier.size(18.dp), tint = Color(0xFF9FB4FF))
                    Text(
                        "adb shell · " + when (target) { 0 -> "this device"; 1 -> peer ?: "other"; else -> other?.label ?: "direct" },
                        style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8C0CC), modifier = Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (running) LoadingIndicator(Modifier.size(24.dp), color = Color(0xFF9FB4FF))
                }
                LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                    if (lines.isEmpty()) item {
                        Text(
                            "Commands run through ADB with shell permissions. Try a quick command below.",
                            style = MaterialTheme.typography.bodySmall, color = Color(0xFF8D96A5),
                        )
                    }
                    items(lines) { l ->
                        Text(
                            l.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = when (l.kind) {
                                0 -> Color(0xFF9FB4FF)
                                2 -> Color(0xFFFF8A80)
                                else -> Color(0xFFE3E7EE)
                            },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            listOf(
                "getprop ro.product.model", "dumpsys battery", "cmd wifi status", "wm size",
                "pm list packages -3", "settings get system screen_brightness",
            ).forEach { q ->
                AssistChip(
                    onClick = { run(q) }, shape = CircleShape,
                    label = { Text(q, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                )
            }
            TextButton(onClick = { lines.clear() }, enabled = lines.isNotEmpty()) { Text("Clear") }
        }
        // Pill input with a run button that morphs from a squircle (idle) to a circle (ready).
        val ready = command.isNotBlank() && !running
        val runCorner by animateDpAsState(if (ready) 28.dp else 16.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "runCorner")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$", fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(10.dp))
                    BasicTextField(
                        value = command, onValueChange = { command = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { run(command); command = "" }),
                        modifier = Modifier.weight(1f).semantics { contentDescription = "adb shell command" },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (command.isEmpty()) Text("adb shell command", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                                inner()
                            }
                        },
                    )
                }
            }
            FilledIconButton(
                onClick = { run(command); command = "" }, enabled = !running,
                shape = RoundedCornerShape(runCorner),
                modifier = Modifier.size(56.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Run")
            }
        }
    }
}

@Composable
private fun ViewerScaffold(
    title: String,
    close: () -> Unit,
    bottom: @Composable () -> Unit = {},
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                windowInsets = WindowInsets(0),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 900.dp).fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                content()
                bottom()
            }
        }
    }
}
