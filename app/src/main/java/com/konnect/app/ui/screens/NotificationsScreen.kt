package com.konnect.app.ui.screens

import android.content.Intent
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

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
                    Text("Notifications", style = MaterialTheme.typography.displaySmall)
                    Text(
                        "From $peerName",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!localStatus.caps.notificationMirror && !NotificationMirrorService.isEnabled(context)) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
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
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            items.forEach { app.connection.dismissRemoteNotification(it.key) }
                        }) { Text("Clear all") }
                    }
                }
                items(items, key = { it.key }) { n ->
                    NotificationRow(n, Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(n: MirroredNotification, modifier: Modifier = Modifier) {
    val app = KonnectApp.instance
    val dismissState = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
        onDismiss = { app.connection.dismissRemoteNotification(n.key) },
        modifier = modifier,
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                val icon = remember(n.iconPng) {
                    n.iconPng?.let { runCatching { it.unb64() }.getOrNull() }
                        ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                }
                if (icon != null) {
                    Image(icon, null, Modifier.size(40.dp).clip(CircleShape))
                } else {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {}
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${n.appName} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.time))}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleSmall)
                    if (n.text.isNotBlank()) {
                        Text(n.text, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { app.connection.dismissRemoteNotification(n.key) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                }
            }
        }
    }
}
