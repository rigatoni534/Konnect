package com.konnect.app.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.NotifAction
import com.konnect.app.core.Packet
import com.konnect.app.core.unb64
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.components.segmentedColors
import com.konnect.app.ui.screens.messages.ContactAvatar
import com.konnect.app.ui.screens.messages.MorphShape
import com.konnect.app.ui.screens.messages.ShapeIllustration
import com.konnect.app.ui.screens.messages.formatListTime
import com.konnect.app.ui.screens.messages.rememberMorph

@Composable
fun NotificationsScreen() {
    val app = KonnectApp.instance
    val context = LocalContext.current
    val state by app.connection.state.collectAsStateWithLifecycle()
    val items by app.connection.remoteNotifications.collectAsStateWithLifecycle()
    val localStatus by app.monitor.status.collectAsStateWithLifecycle()
    val peerName = (state as? LinkState.Connected)?.name ?: "your other device"
    var replying by rememberSaveable { mutableStateOf<String?>(null) }

    NotificationsContent(
        items = items,
        peerName = peerName,
        showAccessCard = !localStatus.caps.notificationMirror && !NotificationMirrorService.isEnabled(context),
        // Buttons and replies need a revision-3 peer; older ones would ignore them.
        canAct = state is LinkState.Connected && app.connection.peerSupports(3),
        replying = replying,
        onReplyingChange = { replying = it },
        onAction = { n, action, text ->
            app.connection.sendPacket(Packet.NotificationAction(n.key, action.index, text))
            if (text != null) app.connection.postMessage("Sent")
            replying = null
        },
        onDismiss = { app.connection.dismissRemoteNotification(it) },
        onAllowAccess = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
    )
}

/** One entry in the flattened notification list: an app header (for groups) or a notification. */
private sealed interface NotifRow {
    val key: String

    data class Header(val pkg: String, val app: String, val count: Int, val expanded: Boolean) : NotifRow {
        override val key get() = "h:$pkg"
    }

    data class Item(val n: MirroredNotification, val index: Int, val count: Int, val grouped: Boolean) : NotifRow {
        override val key get() = n.key
    }
}

/** The screen's content, driven entirely by arguments so it can be rendered in tests. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NotificationsContent(
    items: List<MirroredNotification>,
    peerName: String,
    showAccessCard: Boolean,
    canAct: Boolean,
    replying: String?,
    onReplyingChange: (String?) -> Unit,
    onAction: (MirroredNotification, NotifAction, String?) -> Unit,
    onDismiss: (String) -> Unit,
    onAllowAccess: () -> Unit,
    draft: String = "",
    collapsedApps: Set<String> = emptySet(),
    now: Long = System.currentTimeMillis(),
) {
    var collapsed by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>(
        save = { it.toList() }, restore = { it.toSet() },
    )) { mutableStateOf(collapsedApps) }
    val rows = remember(items, collapsed) {
        val groups = items.groupBy { it.packageName }
        buildList {
            groups.forEach { (pkg, list) ->
                if (list.size > 1) {
                    val open = pkg !in collapsed
                    add(NotifRow.Header(pkg, list.first().appName, list.size, open))
                    if (open) list.forEachIndexed { i, n -> add(NotifRow.Item(n, i, list.size, true)) }
                } else add(NotifRow.Item(list.first(), 0, 1, false))
            }
        }
    }
    ScreenScaffold(
        title = "Notifications",
        subtitle = if (items.isEmpty()) "From $peerName" else "${items.size} from $peerName",
        actions = {
            if (items.isNotEmpty()) {
                IconButton(onClick = { items.forEach { onDismiss(it.key) } }) {
                    Icon(Icons.Rounded.ClearAll, contentDescription = "Clear all")
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                if (showAccessCard) {
                    item(key = "access") { AccessCard(peerName, onAllowAccess, Modifier.animateItem()) }
                }
                if (items.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 48.dp).animateItem(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ShapeIllustration(Icons.Rounded.NotificationsOff, size = 112.dp, main = MaterialShapes.SoftBurst)
                            Text("All caught up", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "Notifications from $peerName appear here and in your notification shade.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 360.dp),
                            )
                        }
                    }
                }
                rows.forEachIndexed { rowIndex, row ->
                    when (row) {
                        is NotifRow.Header -> item(key = row.key) {
                            GroupHeader(
                                row, Modifier.animateItem().padding(top = if (rowIndex == 0) 0.dp else 12.dp),
                                onToggle = { collapsed = if (row.pkg in collapsed) collapsed - row.pkg else collapsed + row.pkg },
                                onClear = { items.filter { it.packageName == row.pkg }.forEach { onDismiss(it.key) } },
                            )
                        }
                        is NotifRow.Item -> item(key = row.key) {
                            val n = row.n
                            NotificationRow(
                                n, now, ListItemDefaults.segmentedShapes(row.index, row.count),
                                Modifier.animateItem().padding(top = if (rowIndex > 0 && row.index == 0 && !row.grouped) 12.dp else 0.dp),
                                canAct = canAct, replying = replying == n.key, draft = draft,
                                onReplyingChange = { open -> onReplyingChange(if (open) n.key else null) },
                                onAction = { a, text -> onAction(n, a, text) },
                                onDismiss = { onDismiss(n.key) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccessCard(peerName: String, onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.padding(bottom = 12.dp),
    ) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                shape = MaterialShapes.Cookie6Sided.toShape(),
                color = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.size(48.dp),
            ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(24.dp)) } }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Share this device's notifications", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Allow notification access so $peerName can see this device's notifications " +
                        "(and so Do Not Disturb can be controlled remotely).",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onAllow, shapes = ButtonDefaults.shapes()) { Text("Allow access") }
            }
        }
    }
}

/** An app's name with its count, a collapse toggle and a clear button; shown for apps with several notifications. */
@Composable
private fun GroupHeader(row: NotifRow.Header, modifier: Modifier, onToggle: () -> Unit, onClear: () -> Unit) {
    val rotation by animateFloatAsState(
        if (row.expanded) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "chevron",
    )
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ContactAvatar(seed = row.pkg, label = row.app, size = 32.dp)
        Text(row.app, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Text("${row.count}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        }
        TextButton(onClick = onClear) { Text("Clear") }
        IconButton(onClick = onToggle) {
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (row.expanded) "Collapse ${row.app}" else "Expand ${row.app}",
                modifier = Modifier.rotate(rotation),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationRow(
    n: MirroredNotification,
    now: Long,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    canAct: Boolean,
    replying: Boolean,
    draft: String,
    onReplyingChange: (Boolean) -> Unit,
    onAction: (NotifAction, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                val progress = dismissState.progress.coerceIn(0f, 1f)
                val c = MaterialTheme.colorScheme
                Box(
                    Modifier.fillMaxSize().background(c.errorContainer, shapes.shape).padding(horizontal = 24.dp),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Icon(
                        Icons.Rounded.DoneAll, null,
                        Modifier.size(28.dp).scale(0.5f + progress * 1.2f),
                        tint = c.onErrorContainer,
                    )
                }
            }
        },
        onDismiss = { onDismiss() },
        modifier = modifier,
    ) {
        val icon = remember(n.iconPng) {
            n.iconPng?.let { runCatching { it.unb64() }.getOrNull() }
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
        val actions = if (canAct) n.actions else emptyList()
        val time = formatListTime(n.time, now)
        SegmentedListItem(
            colors = segmentedColors(),
            shapes = shapes,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            leadingContent = {
                if (icon != null) {
                    Image(icon, null, Modifier.size(44.dp).clip(MaterialShapes.Cookie6Sided.toShape()))
                } else {
                    ContactAvatar(seed = n.packageName, label = n.appName, size = 44.dp)
                }
            },
            overlineContent = {
                Text(
                    if (time.isBlank()) n.appName else "${n.appName} · $time",
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            supportingContent = if (n.text.isNotBlank() || actions.isNotEmpty()) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (n.text.isNotBlank()) Text(n.text, maxLines = 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        if (actions.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                actions.forEach { a ->
                                    FilledTonalButton(
                                        onClick = { if (a.isReply) onReplyingChange(!replying) else onAction(a, null) },
                                        shapes = ButtonDefaults.shapes(),
                                        contentPadding = ButtonDefaults.SmallContentPadding,
                                    ) {
                                        if (a.isReply) {
                                            Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.size(ButtonDefaults.SmallIconSize))
                                            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                                        }
                                        Text(a.title, maxLines = 1)
                                    }
                                }
                            }
                        }
                        val reply = actions.firstOrNull { it.isReply }
                        AnimatedVisibility(
                            replying && reply != null,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            if (reply != null) ReplyField(n, draft) { text -> onAction(reply, text) }
                        }
                    }
                }
            } else null,
            trailingContent = {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                }
            },
        ) { Text(n.title.ifBlank { n.appName }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
    }
}

/** A pill-shaped inline reply field with a send button that morphs from circle to cookie once there is text. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReplyField(n: MirroredNotification, draft: String, onSend: (String) -> Unit) {
    var text by rememberSaveable(n.key) { mutableStateOf(draft) }
    val ready = text.isNotBlank()
    val send = { if (ready) onSend(text.trim()) }
    val c = MaterialTheme.colorScheme
    val morph = rememberMorph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
    val progress by animateFloatAsState(
        if (ready) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "replyMorph",
    )
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Reply to ${n.title.ifBlank { n.appName }}") },
            modifier = Modifier.weight(1f),
            maxLines = 4,
            shape = RoundedCornerShape(24.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = c.surfaceContainerHighest,
                unfocusedContainerColor = c.surfaceContainerHighest,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
        )
        FilledIconButton(
            onClick = { send() },
            enabled = ready,
            modifier = Modifier.size(52.dp).semantics { contentDescription = "Send reply" },
            shapes = IconButtonDefaults.shapes(shape = MorphShape(morph, progress), pressedShape = CircleShape),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = c.primary,
                contentColor = c.onPrimary,
                disabledContainerColor = c.surfaceContainerHighest,
                disabledContentColor = c.onSurfaceVariant.copy(alpha = 0.6f),
            ),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Send, contentDescription = null,
                tint = if (ready) c.onPrimary else c.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}
