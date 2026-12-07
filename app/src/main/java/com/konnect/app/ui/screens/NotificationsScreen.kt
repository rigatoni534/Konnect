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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NotificationsScreen() {
    val app = KonnectApp.instance
    val context = LocalContext.current
    val state by app.connection.state.collectAsStateWithLifecycle()
    val items by app.connection.remoteNotifications.collectAsStateWithLifecycle()
    val localStatus by app.monitor.status.collectAsStateWithLifecycle()
    val peerName = (state as? LinkState.Connected)?.name ?: "your other device"

    ScreenScaffold(
        title = "Notifications",
        subtitle = if (items.isEmpty()) "From $peerName" else "${items.size} from $peerName",
        actions = {
            if (items.isNotEmpty()) {
                IconButton(onClick = { items.forEach { app.connection.dismissRemoteNotification(it.key) } }) {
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
            if (!localStatus.caps.notificationMirror && !NotificationMirrorService.isEnabled(context)) {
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
                            Button(onClick = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }) { Text("Allow access") }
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
                    NotificationRow(n, ListItemDefaults.segmentedShapes(i, items.size), Modifier.animateItem())
                }
            }
        }
    }
    }
}

@Composable
private fun NotificationRow(n: MirroredNotification, shapes: ListItemShapes, modifier: Modifier = Modifier) {
    val app = KonnectApp.instance
    val dismissState = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
        onDismiss = { app.connection.dismissRemoteNotification(n.key) },
        modifier = modifier,
    ) {
        val icon = remember(n.iconPng) {
            n.iconPng?.let { runCatching { it.unb64() }.getOrNull() }
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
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
            supportingContent = if (n.text.isNotBlank()) {
                { Text(n.text, maxLines = 5, overflow = TextOverflow.Ellipsis) }
            } else null,
            trailingContent = {
                IconButton(onClick = { app.connection.dismissRemoteNotification(n.key) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                }
            },
        ) { Text(n.title.ifBlank { n.appName }, style = MaterialTheme.typography.titleSmall) }
    }
}
