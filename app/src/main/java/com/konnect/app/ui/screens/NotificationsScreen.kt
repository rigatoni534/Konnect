package com.konnect.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.components.segmentedColors
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import com.konnect.app.core.NotifAction
import com.konnect.app.core.Packet
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.unb64
import com.konnect.app.service.NotificationMirrorService
import java.text.DateFormat
import java.util.Date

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
) {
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
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (showAccessCard) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Share this device's notifications", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Allow notification access so $peerName can see this device's notifications " +
                                    "(and so Do Not Disturb can be controlled remotely).",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(onClick = onAllowAccess) { Text("Allow access") }
                        }
                    }
                }
            }
            if (items.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = MaterialShapes.SoftBurst.toShape(),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(120.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.NotificationsOff, null, Modifier.size(48.dp))
                            }
                        }
                        Text("All caught up", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Notifications from $peerName appear here and in your notification shade.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                itemsIndexed(items, key = { _, n -> n.key }) { i, n ->
                    NotificationRow(
                        n, ListItemDefaults.segmentedShapes(i, items.size), Modifier.animateItem(),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationRow(
    n: MirroredNotification,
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
        backgroundContent = {},
        onDismiss = { onDismiss() },
        modifier = modifier,
    ) {
        val icon = remember(n.iconPng) {
            n.iconPng?.let { runCatching { it.unb64() }.getOrNull() }
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
        val actions = if (canAct) n.actions else emptyList()
        SegmentedListItem(
            colors = segmentedColors(),
            shapes = shapes,
            verticalAlignment = Alignment.Top,
            leadingContent = {
                if (icon != null) {
                    Image(icon, null, Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()))
                } else {
                    Surface(shape = MaterialShapes.Cookie6Sided.toShape(), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {}
                }
            },
            overlineContent = { Text("${n.appName} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.time))}") },
            supportingContent = if (n.text.isNotBlank() || actions.isNotEmpty()) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (n.text.isNotBlank()) Text(n.text, maxLines = 5, overflow = TextOverflow.Ellipsis)
                        if (actions.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                actions.forEach { a ->
                                    AssistChip(
                                        onClick = { if (a.isReply) onReplyingChange(!replying) else onAction(a, null) },
                                        label = { Text(a.title, maxLines = 1) },
                                        leadingIcon = if (a.isReply) {
                                            { Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.size(18.dp)) }
                                        } else null,
                                    )
                                }
                            }
                        }
                        val reply = actions.firstOrNull { it.isReply }
                        if (replying && reply != null) {
                            var text by rememberSaveable(n.key) { mutableStateOf(draft) }
                            val send = { if (text.isNotBlank()) onAction(reply, text.trim()) }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedTextField(
                                    value = text,
                                    onValueChange = { text = it },
                                    placeholder = { Text("Reply to ${n.title.ifBlank { n.appName }}") },
                                    modifier = Modifier.weight(1f),
                                    maxLines = 4,
                                    shape = MaterialTheme.shapes.large,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { send() }),
                                )
                                FilledIconButton(onClick = { send() }, enabled = text.isNotBlank()) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply")
                                }
                            }
                        }
                    }
                }
            } else null,
            trailingContent = {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                }
            },
        ) { Text(n.title.ifBlank { n.appName }, style = MaterialTheme.typography.titleSmall) }
    }
}
