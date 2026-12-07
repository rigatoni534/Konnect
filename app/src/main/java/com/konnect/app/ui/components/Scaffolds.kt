package com.konnect.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check

/**
 * A tab's frame: an expressive large flexible top app bar (title + subtitle) that collapses as you
 * scroll. The outer app scaffold already handles system bar insets.
 */
@Composable
fun ScreenScaffold(
    title: String,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = subtitle?.let { s -> { Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                navigationIcon = navigationIcon,
                actions = actions,
                windowInsets = WindowInsets(0),
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/** An expressive segmented list: rows share one rounded group with small gaps between them. */
@Composable
fun Segments(vararg rows: (@Composable (ListItemShapes) -> Unit)?) {
    val shown = rows.filterNotNull()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        shown.forEachIndexed { i, row -> row(ListItemDefaults.segmentedShapes(i, shown.size)) }
    }
}

/** Container colors for grouped rows: a tonal surface that stands out from the page. */
@Composable
fun segmentedColors(): ListItemColors {
    val c = MaterialTheme.colorScheme
    return ListItemDefaults.segmentedColors().copy(
        containerColor = c.surfaceContainer,
        selectedContainerColor = c.secondaryContainer,
        disabledContainerColor = c.surfaceContainerLow,
    )
}

/** A whole-row switch inside [Segments]. */
@Composable
fun SegmentedToggle(
    shapes: ListItemShapes,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onChange: (Boolean) -> Unit,
) {
    // A plain clickable row (not a "selected" one): on/off is shown by the switch, so every row in
    // the group keeps the same container and shape.
    SegmentedListItem(
        onClick = { onChange(!checked) },
        shapes = shapes,
        enabled = enabled,
        colors = segmentedColors(),
        modifier = Modifier.semantics { role = Role.Switch; stateDescription = if (checked) "On" else "Off" },
        leadingContent = leading,
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent = if (checked) {
                    { Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
                } else null,
            )
        },
    ) { Text(title) }
}

