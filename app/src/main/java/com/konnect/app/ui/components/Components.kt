package com.konnect.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.konnect.app.core.DeviceKind

fun DeviceKind?.icon(): ImageVector = when (this) {
    DeviceKind.CHROMEBOOK -> Icons.Rounded.Laptop
    DeviceKind.TABLET -> Icons.Rounded.TabletAndroid
    else -> Icons.Rounded.PhoneAndroid
}

fun DeviceKind?.label(): String = when (this) {
    DeviceKind.CHROMEBOOK -> "Chromebook"
    DeviceKind.TABLET -> "Tablet"
    else -> "Phone"
}

/** A device icon set inside one of the Material 3 Expressive shapes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeviceAvatar(
    kind: DeviceKind?,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Surface(
        modifier = modifier.size(size),
        shape = polygon.toShape(),
        color = container,
        contentColor = content,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(kind.icon(), contentDescription = kind.label(), modifier = Modifier.size(size * 0.45f))
        }
    }
}

/** Battery level shown as an expressive wavy ring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatteryRing(
    percent: Int,
    charging: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    showLabel: Boolean = true,
    /** Override the arc color (e.g. onPrimaryContainer on a primaryContainer card). */
    color: androidx.compose.ui.graphics.Color? = null,
    trackColor: androidx.compose.ui.graphics.Color? = null,
) {
    val progress by animateFloatAsState(
        targetValue = (percent.coerceIn(0, 100)) / 100f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "battery",
    )
    val arc = when {
        percent in 0..15 && !charging -> MaterialTheme.colorScheme.error
        color != null -> color
        charging -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Box(
        modifier.size(size).semantics {
            contentDescription = if (percent >= 0) "Battery $percent percent" + if (charging) ", charging" else "" else "Battery unknown"
        },
        contentAlignment = Alignment.Center,
    ) {
        CircularWavyProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(size),
            color = arc,
            trackColor = trackColor ?: androidx.compose.material3.WavyProgressIndicatorDefaults.trackColor,
            stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                width = with(androidx.compose.ui.platform.LocalDensity.current) { (size / 12).toPx() },
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
            trackStroke = androidx.compose.ui.graphics.drawscope.Stroke(
                width = with(androidx.compose.ui.platform.LocalDensity.current) { (size / 12).toPx() },
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
            // Calm waves when idle, lively waves while charging.
            amplitude = { if (charging) 1f else 0.35f },
        )
        if (showLabel) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (percent >= 0) "$percent%" else "–",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                if (charging) Icon(Icons.Rounded.Bolt, null, Modifier.size(14.dp), tint = arc)
            }
        } else if (charging) {
            Icon(Icons.Rounded.Bolt, null, Modifier.size(size * 0.38f), tint = arc)
        }
    }
}

/**
 * A large quick-settings style tile. Its corners morph (rounded square → squircle) and its color
 * changes with the expressive motion scheme when toggled.
 */
@Composable
fun ControlTile(
    icon: ImageVector,
    label: String,
    sublabel: String?,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(
        if (checked) 36.dp else 22.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "corner",
    )
    val container by animateColorAsState(
        if (checked) scheme.primary else scheme.surfaceContainerHigh,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "container",
    )
    val contentColor by animateColorAsState(
        if (checked) scheme.onPrimary else scheme.onSurface,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "content",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = contentColor,
        modifier = modifier
            .heightIn(min = 104.dp)
            .fillMaxWidth()
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            },
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null)
            Text(label, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sublabel != null) {
                Text(
                    sublabel,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = contentColor.copy(alpha = if (enabled) 0.8f else 0.5f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
    )
}
