package com.konnect.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.LinkState
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.unb64
import com.konnect.app.transfer.formatBytes
import com.konnect.app.ui.components.ScreenScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** What the grid should say when there is nothing to show. */
internal sealed interface PhotosStatus {
    data object Ready : PhotosStatus
    data object NotConnected : PhotosStatus
    data class NeedsUpdate(val peer: String) : PhotosStatus
    data class Waiting(val message: String) : PhotosStatus
    data object Empty : PhotosStatus
}

/**
 * The other device's photo gallery, opened from the Remote tab. [onBack] returns to the Remote
 * home.
 */
@Composable
fun PhotosScreen(onBack: () -> Unit) {
    val app = KonnectApp.instance
    val viewer = app.galleryViewer
    val link by app.connection.state.collectAsStateWithLifecycle()
    val items by viewer.items.collectAsStateWithLifecycle()
    val total by viewer.total.collectAsStateWithLifecycle()
    val loading by viewer.loading.collectAsStateWithLifecycle()
    val downloaded by viewer.downloaded.collectAsStateWithLifecycle()
    val states by app.remoteViewer.featureStates.collectAsStateWithLifecycle()

    val connected = link as? LinkState.Connected
    val peer = connected?.name
    val supported = connected != null && connected.revision >= 3
    val photoState = states[RemoteFeature.PHOTOS]

    LaunchedEffect(connected?.deviceId, connected?.revision) {
        if (supported) viewer.refresh()
    }

    val status = when {
        connected == null -> PhotosStatus.NotConnected
        !supported -> PhotosStatus.NeedsUpdate(connected.name)
        items.isNotEmpty() -> PhotosStatus.Ready
        photoState != null && !photoState.active && photoState.message.isNotBlank() -> PhotosStatus.Waiting(
            if (photoState.message.startsWith("Waiting for permission")) "Waiting for permission on $peer. Tap Allow there, then try again."
            else photoState.message
        )
        else -> PhotosStatus.Empty
    }

    PhotosContent(
        peer = peer ?: "your device",
        items = items, total = total, loading = loading && supported, downloaded = downloaded, status = status,
        onBack = onBack,
        onLoadMore = viewer::loadMore,
        onRefresh = viewer::refresh,
        onDownload = viewer::download,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PhotosContent(
    peer: String,
    items: List<GalleryItem>,
    total: Int,
    loading: Boolean,
    downloaded: Set<Long>,
    status: PhotosStatus,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onDownload: (List<Long>) -> Unit,
    initialSelection: Set<Long> = emptySet(),
) {
    var selected by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<Long>, Long>(
        save = { it.toList() }, restore = { it.toSet() },
    )) { mutableStateOf(initialSelection) }
    var preview by remember { mutableStateOf<GalleryItem?>(null) }
    val selecting = selected.isNotEmpty()
    // Drop selections for photos that are no longer listed (refresh, reconnect).
    LaunchedEffect(items) { if (selected.isNotEmpty()) selected = selected.filter { id -> items.any { it.id == id } }.toSet() }
    BackHandler(selecting) { selected = emptySet() }

    ScreenScaffold(
        title = if (selecting) "${selected.size} selected" else "Photos on $peer",
        subtitle = when {
            selecting -> "Tap photos to select more"
            total > 0 -> "$total photos"
            else -> null
        },
        navigationIcon = {
            IconButton(onClick = { if (selecting) selected = emptySet() else onBack() }) {
                if (selecting) Icon(Icons.Rounded.Close, "Clear selection")
                else Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
            }
        },
        actions = {
            if (items.isNotEmpty()) {
                IconButton(onClick = { selected = items.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all loaded photos") }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(selecting, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                ExtendedFloatingActionButton(
                    onClick = { onDownload(selected.toList()); selected = emptySet() },
                    icon = { Icon(Icons.Rounded.Download, null) },
                    text = { Text("Download (${selected.size})") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (status == PhotosStatus.Ready || items.isNotEmpty()) {
                PhotoGrid(
                    items = items, total = total, loading = loading, downloaded = downloaded, selected = selected,
                    selecting = selecting, onLoadMore = onLoadMore,
                    onToggle = { id -> selected = if (id in selected) selected - id else selected + id },
                    onOpen = { preview = it },
                )
            } else if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(64.dp))
                }
            } else {
                EmptyState(status, peer, onRefresh)
            }
        }
    }

    preview?.let { item ->
        PreviewDialog(
            item, item.id in downloaded,
            onDownload = { onDownload(listOf(item.id)); preview = null },
            onDismiss = { preview = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGrid(
    items: List<GalleryItem>,
    total: Int,
    loading: Boolean,
    downloaded: Set<Long>,
    selected: Set<Long>,
    selecting: Boolean,
    onLoadMore: () -> Unit,
    onToggle: (Long) -> Unit,
    onOpen: (GalleryItem) -> Unit,
) {
    val state = rememberLazyGridState()
    val nearEnd by remember(items.size) {
        derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= items.size - 12
        }
    }
    LaunchedEffect(nearEnd, items.size, total, loading) {
        if (nearEnd && !loading && items.size < total) onLoadMore()
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(110.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(items, key = { it.id }) { item ->
            PhotoCell(
                item, isSelected = item.id in selected, isDownloaded = item.id in downloaded,
                onClick = { if (selecting) onToggle(item.id) else onOpen(item) },
                onLongClick = { onToggle(item.id) },
            )
        }
        if (loading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(48.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    item: GalleryItem,
    isSelected: Boolean,
    isDownloaded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val corner by animateDpAsState(if (isSelected) 28.dp else 14.dp, label = "corner")
    val scale by animateFloatAsState(if (isSelected) 0.88f else 1f, label = "scale")
    val thumb = rememberThumb(item)
    val c = MaterialTheme.colorScheme
    Box(
        Modifier
            .aspectRatio(1f)
            .scale(scale)
            .clip(RoundedCornerShape(corner))
            .background(c.surfaceContainerHigh)
            .semantics { contentDescription = "${item.name}${if (isSelected) ", selected" else ""}" }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.BrokenImage, null, Modifier.align(Alignment.Center).size(28.dp), tint = c.onSurfaceVariant)
        }
        AnimatedVisibility(
            isSelected, modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
        ) {
            Surface(shape = CircleShape, color = c.primary, contentColor = c.onPrimary) {
                Icon(Icons.Rounded.Check, "Selected", Modifier.padding(3.dp).size(18.dp))
            }
        }
        if (isDownloaded) {
            Surface(
                shape = CircleShape, color = c.tertiaryContainer, contentColor = c.onTertiaryContainer,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
            ) {
                Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.padding(3.dp).size(16.dp))
            }
        }
    }
}

/** Decodes the item's JPEG thumbnail off the main thread. */
@Composable
private fun rememberThumb(item: GalleryItem): ImageBitmap? =
    produceState<ImageBitmap?>(null, item.id, item.thumb) {
        value = if (item.thumb.isEmpty()) null else withContext(Dispatchers.Default) {
            runCatching {
                val bytes = item.thumb.unb64()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }.value

@Composable
private fun PreviewDialog(item: GalleryItem, downloaded: Boolean, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val thumb = rememberThumb(item)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumb != null) Image(thumb, item.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Rounded.BrokenImage, null, Modifier.size(40.dp))
                }
                val date = if (item.date > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.date)) else null
                Text(
                    listOfNotNull(date, if (item.width > 0) "${item.width}×${item.height}" else null, formatBytes(item.size)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (downloaded) Text("Already saved to Pictures/Konnect", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = onDownload) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Text(if (downloaded) "  Download again" else "  Download")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun EmptyState(status: PhotosStatus, peer: String, onRefresh: () -> Unit) {
    val (title, body, retry) = when (status) {
        PhotosStatus.NotConnected -> Triple("Not connected", "Connect to your phone to browse its photos.", false)
        is PhotosStatus.NeedsUpdate -> Triple("Update needed", "Update Konnect on ${status.peer} to browse its photos.", false)
        is PhotosStatus.Waiting -> Triple("Waiting for permission", status.message, true)
        else -> Triple("No photos yet", "Nothing came back from $peer. If you just allowed photos there, try again.", true)
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (retry) Button(onClick = onRefresh) { Text("Try again") }
    }
}
