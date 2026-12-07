package com.konnect.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.MediaInfo
import com.konnect.app.media.MediaMath
import kotlinx.coroutines.delay

/** What's playing on the other device, with transport controls. Emits nothing when nothing is playing. */
@Composable
fun NowPlayingCard(modifier: Modifier = Modifier) {
    val np = KonnectApp.instance.nowPlaying
    val info by np.media.collectAsStateWithLifecycle()
    val art by np.art.collectAsStateWithLifecycle()
    val current = info ?: return
    NowPlayingCard(
        info = current,
        art = art,
        position = np::positionNow,
        onPlayPause = np::playPause,
        onPrevious = np::previous,
        onNext = np::next,
        onSeek = np::seekTo,
        modifier = modifier,
    )
}

/** State-driven version, so previews and tests don't need a connection. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NowPlayingCard(
    info: MediaInfo,
    art: ImageBitmap?,
    position: (MediaInfo) -> Long,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Re-read the position once a second while playing.
    var pos by remember { mutableLongStateOf(position(info)) }
    LaunchedEffect(info) {
        pos = position(info)
        while (info.playing) {
            delay(1000)
            pos = position(info)
        }
    }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = info.durationMs
    val fraction = if (duration > 0) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shown = dragging ?: fraction
    val shownMs = if (duration > 0) (shown * duration).toLong() else pos

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val artShape = MaterialShapes.Cookie9Sided.toShape()
                if (art != null) {
                    Image(
                        art, contentDescription = "Album art", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(artShape),
                    )
                } else {
                    Surface(shape = artShape, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(96.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.MusicNote, null, Modifier.size(44.dp),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        info.title.ifBlank { "Unknown title" },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val sub = listOf(info.artist, info.app).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(
                            sub, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            if (duration > 0) {
                if (info.canSeek) {
                    Slider(
                        value = shown,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { onSeek((it * duration).toLong()); pos = (it * duration).toLong() }
                            dragging = null
                        },
                        // The default inactive track matches secondaryContainer, so it would vanish.
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            inactiveTrackColor = androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.2f),
                            inactiveTickColor = androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.5f),
                        ),
                    )
                } else {
                    LinearWavyProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(MediaMath.formatTime(shownMs), style = MaterialTheme.typography.labelMedium)
                    Text(MediaMath.formatTime(duration), style = MaterialTheme.typography.labelMedium)
                }
            } else if (info.playing) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val side = IconButtonDefaults.mediumContainerSize()
                val wide = IconButtonDefaults.mediumContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)
                FilledTonalIconButton(onClick = onPrevious, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(side)) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous")
                }
                // Round when paused, square when playing; the shape morphs between them.
                FilledIconToggleButton(
                    checked = info.playing,
                    onCheckedChange = { onPlayPause() },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    colors = IconButtonDefaults.filledIconToggleButtonColors(
                        checkedContainerColor = MaterialTheme.colorScheme.primary,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.size(wide),
                ) {
                    Icon(
                        if (info.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (info.playing) "Pause" else "Play", Modifier.size(32.dp),
                    )
                }
                FilledTonalIconButton(onClick = onNext, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(side)) {
                    Icon(Icons.Rounded.SkipNext, "Next")
                }
            }
        }
    }
}
