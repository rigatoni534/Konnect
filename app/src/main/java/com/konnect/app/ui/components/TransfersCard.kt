package com.konnect.app.ui.components

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.transfer.Transfer
import com.konnect.app.transfer.TransferDirection
import com.konnect.app.transfer.TransferManager
import com.konnect.app.transfer.TransferState
import com.konnect.app.transfer.formatBytes

/** Active and recent file transfers. Emits nothing when there are none. */
@Composable
fun TransfersCard(modifier: Modifier = Modifier) {
    val transfers = KonnectApp.instance.transfers
    val list by transfers.transfers.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TransfersCardContent(
        list, modifier,
        onCancel = { transfers.cancel(it) },
        onOpen = { t ->
            val intent = TransferManager.openIntent(t) ?: return@TransfersCardContent
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                KonnectApp.instance.connection.postMessage("No app can open ${t.name}")
            } catch (e: SecurityException) {
                KonnectApp.instance.connection.postMessage("Couldn't open ${t.name}")
            }
        },
    )
}

/** Returns a function that opens the system file picker and sends the chosen files. */
@Composable
fun rememberSendFilesLauncher(): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) KonnectApp.instance.transfers.send(uris)
    }
    return remember(launcher) { { launcher.launch(arrayOf("*/*")) } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TransfersCardContent(
    list: List<Transfer>,
    modifier: Modifier = Modifier,
    onCancel: (Long) -> Unit = {},
    onOpen: (Transfer) -> Unit = {},
) {
    if (list.isEmpty()) return
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(
                "File transfers", style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            )
            list.forEach { t -> TransferRow(t, onCancel, onOpen) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferRow(t: Transfer, onCancel: (Long) -> Unit, onOpen: (Transfer) -> Unit) {
    val out = t.direction == TransferDirection.OUT
    val canOpen = !out && t.state == TransferState.DONE && t.uri != null
    val c = MaterialTheme.colorScheme
    val dir = if (out) "to" else "from"
    val detail = when (t.state) {
        TransferState.ACTIVE -> "$dir ${t.peer} · ${formatBytes(t.bytesDone)} of ${formatBytes(t.size)}"
        TransferState.DONE -> "$dir ${t.peer} · ${formatBytes(t.size)}" + if (canOpen) " · Tap to open" else ""
        TransferState.FAILED -> t.error ?: "Failed"
        TransferState.CANCELLED -> "Cancelled · $dir ${t.peer}"
    }
    Row(
        Modifier.fillMaxWidth()
            .then(if (canOpen) Modifier.clickable { onOpen(t) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = when (t.state) {
                TransferState.DONE -> MaterialShapes.Cookie9Sided.toShape()
                TransferState.FAILED -> MaterialShapes.Sunny.toShape()
                else -> CircleShape
            },
            color = when (t.state) {
                TransferState.FAILED -> c.errorContainer
                TransferState.DONE -> c.tertiaryContainer
                else -> c.secondaryContainer
            },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                when (t.state) {
                    TransferState.FAILED -> Icons.Rounded.ErrorOutline
                    TransferState.DONE -> Icons.Rounded.CheckCircle
                    else -> if (out) Icons.Rounded.Upload else Icons.Rounded.Download
                },
                contentDescription = if (out) "Sent file" else "Received file",
                modifier = Modifier.padding(9.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (t.state == TransferState.ACTIVE) {
                Spacer(Modifier.height(6.dp))
                LinearWavyProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (t.state == TransferState.ACTIVE) {
            IconButton(onClick = { onCancel(t.id) }) { Icon(Icons.Rounded.Close, "Cancel ${t.name}") }
        }
    }
}
