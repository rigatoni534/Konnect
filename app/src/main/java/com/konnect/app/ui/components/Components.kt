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
fun BatteryRing(percent: Int, charging: Boolean, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val progress by animateFloatAsState(
        targetValue = (percent.coerceIn(0, 100)) / 100f,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "battery",
    )
    val color = when {
        charging -> MaterialTheme.colorScheme.tertiary
        percent in 0..15 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(size),
            color = color,
            // Calm waves when idle, lively waves while charging.
            amplitude = { if (charging) 1f else 0.35f },
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (percent >= 0) "$percent%" else "–",
                style = MaterialTheme.typography.titleLarge,
            )
            if (charging) Text("⚡", style = MaterialTheme.typography.labelSmall)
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
        if (checked) 32.dp else 18.dp,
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
            .heightIn(min = 96.dp)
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
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
    )
}
