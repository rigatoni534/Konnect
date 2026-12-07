package com.konnect.app.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.LinkState
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.unb64
import com.konnect.app.transfer.formatBytes
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.screens.messages.ShapeIllustration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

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
    // Keep the last count so the toolbar doesn't read "0 selected" while it animates out.
    var shownCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    if (selecting) shownCount = selected.size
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
            if (items.isNotEmpty() && !selecting) {
                IconButton(onClick = { selected = items.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all loaded photos") }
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
                    ContainedLoadingIndicator(Modifier.size(72.dp))
                }
            } else {
                EmptyState(status, peer, onRefresh)
            }
            AnimatedVisibility(
                selecting,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                enter = slideInVertically { it } + scaleIn() + fadeIn(),
                exit = slideOutVertically { it } + scaleOut() + fadeOut(),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    floatingActionButton = {
                        FloatingToolbarDefaults.VibrantFloatingActionButton(
                            onClick = { onDownload(selected.toList()); selected = emptySet() },
                        ) { Icon(Icons.Rounded.Download, "Download $shownCount photos") }
                    },
                    colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                ) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Clear selection") }
                    Text("$shownCount selected", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { selected = items.map { it.id }.toSet() }) {
                        Icon(Icons.Rounded.SelectAll, "Select all loaded photos")
                    }
                }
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

/** A grid entry: a day header or a photo. */
private sealed interface PhotoRow {
    data class Header(val label: String) : PhotoRow
    data class Photo(val item: GalleryItem) : PhotoRow
}

private fun buildPhotoRows(items: List<GalleryItem>, now: Long = System.currentTimeMillis()): List<PhotoRow> {
    val zone = ZoneId.systemDefault()
    val locale = Locale.getDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val sameYear = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
    val otherYear = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
    val rows = ArrayList<PhotoRow>()
    var lastLabel: String? = null
    for (item in items) {
        val label = if (item.date <= 0) null else {
            val d = Instant.ofEpochMilli(item.date).atZone(zone).toLocalDate()
            when {
                d == today -> "Today"
                d == today.minusDays(1) -> "Yesterday"
                d.year == today.year -> sameYear.format(d)
                else -> otherYear.format(d)
            }
        }
        if (label != null && label != lastLabel) rows += PhotoRow.Header(label)
        if (label != null) lastLabel = label
        rows += PhotoRow.Photo(item)
    }
    return rows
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
    val rows = remember(items) { buildPhotoRows(items) }
    val nearEnd by remember(rows.size) {
        derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= rows.size - 12
        }
    }
    LaunchedEffect(nearEnd, items.size, total, loading) {
        if (nearEnd && !loading && items.size < total) onLoadMore()
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(
            rows,
            key = { if (it is PhotoRow.Photo) it.item.id else (it as PhotoRow.Header).label },
            span = { if (it is PhotoRow.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
        ) { row ->
            when (row) {
                is PhotoRow.Header -> Text(
                    row.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 4.dp).animateItem(),
                )
                is PhotoRow.Photo -> {
                    val item = row.item
                    PhotoCell(
                        item, isSelected = item.id in selected, isDownloaded = item.id in downloaded, selecting = selecting,
                        modifier = Modifier.animateItem(),
                        onClick = { if (selecting) onToggle(item.id) else onOpen(item) },
                        onLongClick = { onToggle(item.id) },
                    )
                }
            }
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
    selecting: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // Selected tiles shrink and round into a squircle, springing with the expressive motion scheme.
    val corner by animateDpAsState(
        if (isSelected) 36.dp else 20.dp, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "corner",
    )
    val scale by animateFloatAsState(
        if (isSelected) 0.88f else 1f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "scale",
    )
    val thumb = rememberThumb(item)
    val c = MaterialTheme.colorScheme
    Box(
        modifier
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
        if (isSelected) Box(Modifier.fillMaxSize().background(c.primary.copy(alpha = 0.18f)))
        if (selecting && !isSelected) {
            Box(
                Modifier.align(Alignment.TopStart).padding(10.dp).size(24.dp)
                    .background(Color.Black.copy(alpha = 0.2f), CircleShape)
                    .border(2.dp, Color.White, CircleShape),
            )
        }
        AnimatedVisibility(
            isSelected, modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
            exit = scaleOut() + fadeOut(),
        ) {
            Surface(shape = CircleShape, color = c.primary, contentColor = c.onPrimary) {
                Icon(Icons.Rounded.Check, "Selected", Modifier.padding(3.dp).size(18.dp))
            }
        }
        if (isDownloaded) {
            Surface(
                shape = CircleShape, color = c.tertiaryContainer, contentColor = c.onTertiaryContainer,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            ) {
                Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.padding(4.dp).size(16.dp))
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

/** A full-screen preview: the photo scales up out of a scrim, with its details and a download button. */
@Composable
private fun PreviewDialog(item: GalleryItem, downloaded: Boolean, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val thumb = rememberThumb(item)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "preview")
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f * p.coerceIn(0f, 1f))),
        ) {
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth()
                    .graphicsLayer {
                        val s = 0.8f + 0.2f * p
                        scaleX = s; scaleY = s; alpha = p.coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape((28 * (1f - p.coerceIn(0f, 1f))).dp))
                    .aspectRatio(if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height else 1f),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) Image(thumb, item.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.BrokenImage, null, Modifier.size(48.dp), tint = Color.White)
            }
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close preview", tint = Color.White) }
                Text(
                    item.name, color = Color.White, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp),
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val date = if (item.date > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.date)) else null
                Text(
                    listOfNotNull(date, if (item.width > 0) "${item.width}×${item.height}" else null, formatBytes(item.size)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center,
                )
                if (downloaded) Text("Already saved to Pictures/Konnect", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                Button(onClick = onDownload, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(ButtonDefaults.IconSize))
                    Text(if (downloaded) "  Download again" else "  Download")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState(status: PhotosStatus, peer: String, onRefresh: () -> Unit) {
    val spec = when (status) {
        PhotosStatus.NotConnected -> Spec(Icons.Rounded.LinkOff, "Not connected", "Connect to your phone to browse its photos.", false)
        is PhotosStatus.NeedsUpdate -> Spec(Icons.Rounded.SystemUpdate, "Update needed", "Update Konnect on ${status.peer} to browse its photos.", false)
        is PhotosStatus.Waiting -> Spec(Icons.Rounded.HourglassTop, "Waiting for permission", status.message, true)
        else -> Spec(Icons.Rounded.PhotoLibrary, "No photos yet", "Nothing came back from $peer. If you just allowed photos there, try again.", true)
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        ShapeIllustration(
            spec.icon, size = 112.dp,
            main = if (status is PhotosStatus.Waiting) MaterialShapes.Sunny else MaterialShapes.Cookie9Sided,
            container = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Text(spec.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            spec.body, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (spec.retry) Button(onClick = onRefresh, shapes = ButtonDefaults.shapes()) { Text("Try again") }
    }
}

private data class Spec(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val body: String, val retry: Boolean)
