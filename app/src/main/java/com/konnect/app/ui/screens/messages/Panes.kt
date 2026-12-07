package com.konnect.app.ui.screens.messages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.konnect.app.core.SmsThread
import com.konnect.app.telephony.SendState
import com.konnect.app.ui.components.ScreenScaffold
import com.konnect.app.ui.components.segmentedColors

private val WIDE_BREAKPOINT = 600.dp

/** Thread list and conversation: side by side on wide windows, one after the other on narrow ones. */
@Composable
internal fun MessagesContent(ui: MessagesUi, actions: MessagesActions, initialSelected: Long? = null) {
    var selected by rememberSaveable { mutableStateOf(initialSelected) }
    val select: (Long?) -> Unit = { id ->
        selected = id
        if (id != null) actions.onOpen(id) else actions.onClose()
    }
    val thread = ui.threads.firstOrNull { it.threadId == selected }

    if (ui.blocker != null) {
        BlockerPane(ui.peerName, ui.blocker, ui.loadingList, actions.onRefresh)
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE_BREAKPOINT
        if (wide) {
            Row(Modifier.fillMaxSize().padding(end = 12.dp, bottom = 12.dp)) {
                Box(Modifier.width(380.dp).fillMaxHeight()) {
                    ThreadListPane(ui, selected, select, actions)
                }
                Spacer(Modifier.width(8.dp))
                // The detail pane is its own rounded card, like Google Messages on large screens.
                Surface(
                    Modifier.weight(1f).fillMaxHeight().padding(top = 12.dp),
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    if (thread != null) {
                        ConversationPane(ui, thread, actions, onBack = null, wide = true)
                    } else {
                        PickAConversation()
                    }
                }
            }
        } else if (thread == null) {
            ThreadListPane(ui, selected, select, actions)
        } else {
            BackHandler { select(null) }
            ConversationPane(ui, thread, actions, onBack = { select(null) }, wide = false)
        }
    }
}

// ====================================================================== thread list

/** True at the top of the list and while the user scrolls toward it; false while scrolling down. */
@Composable
private fun LazyListState.showsExpandedFab(): Boolean {
    var prevIndex by remember(this) { mutableIntStateOf(firstVisibleItemIndex) }
    var prevOffset by remember(this) { mutableIntStateOf(firstVisibleItemScrollOffset) }
    return remember(this) {
        derivedStateOf {
            val up = if (prevIndex != firstVisibleItemIndex) prevIndex > firstVisibleItemIndex
            else prevOffset >= firstVisibleItemScrollOffset
            prevIndex = firstVisibleItemIndex
            prevOffset = firstVisibleItemScrollOffset
            up || !canScrollBackward
        }
    }.value
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThreadListPane(ui: MessagesUi, selected: Long?, select: (Long?) -> Unit, actions: MessagesActions) {
    var composing by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val fabExpanded = listState.showsExpandedFab()
    val shown = remember(ui.threads, query) {
        val q = query.trim()
        if (q.isEmpty()) ui.threads
        else ui.threads.filter { it.name.contains(q, true) || it.address.contains(q, true) || it.snippet.contains(q, true) }
    }
    ScreenScaffold(
        title = "Messages",
        subtitle = ui.peerName,
        actions = {
            IconButton(onClick = actions.onRefresh) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Start chat") },
                icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { composing = true },
                expanded = fabExpanded,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = ui.loadingList && ui.threads.isNotEmpty(),
            onRefresh = actions.onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                ui.threads.isEmpty() && ui.loadingList -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ContainedLoadingIndicator(Modifier.size(72.dp))
                }
                ui.threads.isEmpty() -> EmptyState(
                    Icons.AutoMirrored.Rounded.Chat, "No conversations",
                    "Texts on ${ui.peerName} show up here. Start one with Start chat.",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    item(key = "search") {
                        SearchField(query, { query = it }, Modifier.padding(bottom = 12.dp).animateItem())
                    }
                    if (shown.isEmpty()) {
                        item(key = "no-results") {
                            Column(
                                Modifier.fillMaxWidth().padding(top = 32.dp).animateItem(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.SearchOff, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("No matches", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Nothing found for \"${query.trim()}\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    itemsIndexed(shown, key = { _, t -> t.threadId }) { i, t ->
                        ThreadRow(
                            t, ui.now, selected == t.threadId,
                            ListItemDefaults.segmentedShapes(i, shown.size),
                            Modifier.animateItem(),
                        ) { select(t.threadId) }
                    }
                }
            }
        }
    }
    if (composing) {
        NewMessageDialog(
            onDismiss = { composing = false },
            onStart = { number ->
                composing = false
                select(actions.onNewConversation(number))
            },
        )
    }
}

/** A pill-shaped search field that filters the thread list locally. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Search conversations") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            AnimatedVisibility(query.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear search") }
            }
        },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedContainerColor = c.surfaceContainerHigh,
            unfocusedContainerColor = c.surfaceContainerHigh,
        ),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThreadRow(
    t: SmsThread,
    now: Long,
    selected: Boolean,
    shapes: androidx.compose.material3.ListItemShapes,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val title = t.name.ifBlank { t.address }
    val unread = t.unread
    val c = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = segmentedColors().let {
            if (selected) it.copy(containerColor = c.surfaceContainerHighest) else it
        },
        modifier = modifier.semantics { if (unread) contentDescription = "Unread conversation with $title" },
        leadingContent = { ContactAvatar(seed = t.address, label = t.name, size = 48.dp) },
        supportingContent = {
            Text(
                t.snippet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (unread) c.onSurface else c.onSurfaceVariant,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    formatListTime(t.date, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (unread) c.primary else c.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                )
                if (unread) {
                    Box(Modifier.size(12.dp).background(c.primary, CircleShape))
                } else {
                    Spacer(Modifier.size(12.dp))
                }
            }
        },
    ) {
        Text(
            title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun NewMessageDialog(onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var number by remember { mutableStateOf("") }
    val valid = number.count { it.isDigit() } >= 3
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Edit, null) },
        title = { Text("Start chat") },
        text = {
            OutlinedTextField(
                value = number,
                onValueChange = { number = it.filter { c -> c.isDigit() || c in "+-() ." } },
                label = { Text("Phone number") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
        },
        confirmButton = { TextButton(onClick = { onStart(number.trim()) }, enabled = valid) { Text("Start") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ====================================================================== conversation

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConversationPane(
    ui: MessagesUi,
    thread: SmsThread,
    actions: MessagesActions,
    onBack: (() -> Unit)?,
    wide: Boolean,
) {
    val messages = ui.messages[thread.threadId].orEmpty()
    val rows = remember(messages, ui.sending, ui.now) { buildChatRows(messages, ui.sending, ui.now) }
    val listState = rememberLazyListState()
    LaunchedEffect(thread.threadId) { if (rows.isNotEmpty()) listState.scrollToItem(rows.lastIndex) }
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex) }
    val title = thread.name.ifBlank { thread.address }
    val container = if (wide) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface

    Scaffold(
        modifier = Modifier.imePadding(),
        contentWindowInsets = WindowInsets(0),
        containerColor = container,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ContactAvatar(seed = thread.address, label = thread.name, size = 40.dp)
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            if (thread.name.isNotBlank()) {
                                Text(
                                    thread.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = container),
                windowInsets = WindowInsets(0),
            )
        },
        bottomBar = { InputBar(container) { text -> actions.onSend(thread.address, text) } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (rows.isEmpty()) {
                if (thread.threadId in ui.loadingThreads) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator(Modifier.size(72.dp)) }
                } else EmptyState(Icons.AutoMirrored.Rounded.Chat, "No messages yet", "Say hello to $title.")
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(rows.size, key = { rows[it].key }) { i ->
                        when (val row = rows[i]) {
                            is ChatRow.Day -> DayHeader(row.label, Modifier.animateItem())
                            is ChatRow.Bubble -> BubbleRow(row, wide, Modifier.animateItem()) { id -> actions.onRetry(id) }
                        }
                    }
                }
            }
        }
    }
}

/** A day separator as a small tonal pill. */
@Composable
private fun DayHeader(label: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun BubbleRow(row: ChatRow.Bubble, wide: Boolean, modifier: Modifier, onRetry: (Long) -> Unit) {
    val sms = row.sms
    val out = sms.outgoing
    val sendState = row.send?.state
    val failed = sendState == SendState.FAILED
    val sending = sendState == SendState.SENDING
    val colors = MaterialTheme.colorScheme
    val bubbleColor by animateColorAsState(
        when {
            failed -> colors.errorContainer
            out -> if (sending) colors.primary.copy(alpha = 0.72f) else colors.primary
            else -> if (wide) colors.surfaceContainerHighest else colors.surfaceContainerHigh
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "bubble",
    )
    val big = 22.dp
    val small = 6.dp
    // The side the tail is on gets the small corners, but only inside a run of messages.
    val shape: Shape = if (out) {
        RoundedCornerShape(big, if (row.first) big else small, if (row.last) big else small, big)
    } else {
        RoundedCornerShape(if (row.first) big else small, big, big, if (row.last) big else small)
    }
    Column(
        modifier.fillMaxWidth().padding(top = if (row.first) 8.dp else 0.dp),
        horizontalAlignment = if (out) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = shape,
            color = bubbleColor,
            contentColor = when {
                failed -> colors.onErrorContainer
                out -> colors.onPrimary
                else -> colors.onSurface
            },
            modifier = Modifier.widthIn(max = 480.dp)
                .let { if (failed) it.clickable(onClickLabel = "Retry sending") { onRetry(-sms.id) } else it },
        ) {
            Text(sms.body, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
        val status = when (sendState) {
            SendState.SENDING -> "Sending…"
            SendState.FAILED -> "Not sent. Tap to retry"
            SendState.SENT -> "Sent"
            null -> if (row.last) row.time else null
        }
        if (status != null) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (sending) Icon(Icons.Rounded.Schedule, null, Modifier.size(12.dp), tint = colors.onSurfaceVariant)
                if (failed) Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(14.dp), tint = colors.error)
                Text(
                    status,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (failed) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InputBar(container: Color, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val canSend = text.isNotBlank()
    val c = MaterialTheme.colorScheme
    // The send button morphs from a circle to a nine-sided cookie when there is something to send.
    val morph = rememberMorph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
    val progress by animateFloatAsState(
        if (canSend) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "sendMorph",
    )
    val shape = MorphShape(morph, progress)
    Surface(color = container) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Text message") },
                maxLines = 5,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = c.surfaceContainerHighest,
                    unfocusedContainerColor = c.surfaceContainerHighest,
                ),
            )
            FilledIconButton(
                onClick = {
                    val t = text
                    text = ""
                    onSend(t)
                },
                enabled = canSend,
                modifier = Modifier.size(56.dp),
                shapes = IconButtonDefaults.shapes(shape = shape, pressedShape = CircleShape),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary,
                    disabledContainerColor = c.surfaceContainerHighest,
                    disabledContentColor = c.onSurfaceVariant.copy(alpha = 0.6f),
                ),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Send, contentDescription = "Send",
                    tint = if (canSend) c.onPrimary else c.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

// ====================================================================== states & pieces

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickAConversation() {
    EmptyState(
        Icons.AutoMirrored.Rounded.Chat, "Pick a conversation",
        "Choose a chat on the left, or start a new one.",
        main = MaterialShapes.Cookie12Sided,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    main: androidx.graphics.shapes.RoundedPolygon = MaterialShapes.SoftBurst,
) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        ShapeIllustration(icon, size = 112.dp, main = main)
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BlockerPane(peerName: String, blocker: Blocker, loading: Boolean, onRetry: () -> Unit) {
    val waiting = blocker.title.startsWith("Waiting")
    val icon = when {
        blocker.title.startsWith("Not connected") -> Icons.Rounded.LinkOff
        waiting -> Icons.Rounded.HourglassTop
        else -> Icons.Rounded.LockOpen
    }
    ScreenScaffold("Messages", peerName) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            ShapeIllustration(
                icon, size = 112.dp,
                main = if (waiting) MaterialShapes.Sunny else MaterialShapes.Cookie9Sided,
            )
            Text(blocker.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                blocker.message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
            if (blocker.canRetry) {
                Spacer(Modifier.size(4.dp))
                Button(onClick = onRetry, enabled = !loading) {
                    if (loading) LoadingIndicator(Modifier.size(24.dp)) else Text("Try again")
                }
            }
        }
    }
}

private val AVATAR_SHAPES @Composable get() = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Clover4Leaf,
    MaterialShapes.Flower, MaterialShapes.SoftBurst, MaterialShapes.Pentagon, MaterialShapes.Sunny,
)

/** The contact's initial in a colored expressive shape; both vary by [seed]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ContactAvatar(seed: String, label: String, size: androidx.compose.ui.unit.Dp) {
    val c = MaterialTheme.colorScheme
    val palette = listOf(
        c.primaryContainer to c.onPrimaryContainer,
        c.secondaryContainer to c.onSecondaryContainer,
        c.tertiaryContainer to c.onTertiaryContainer,
        c.errorContainer to c.onErrorContainer,
    )
    val hash = normalizeSeed(seed)
    val (bg, fg) = palette[hash % palette.size]
    val shapes = AVATAR_SHAPES
    val initial = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    Surface(shape = shapes[(hash / 4) % shapes.size].toShape(), color = bg, contentColor = fg, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            if (initial != null) Text(initial.toString(), style = MaterialTheme.typography.titleMedium)
            else Icon(Icons.Rounded.Person, null, Modifier.size(size * 0.5f))
        }
    }
}

private fun normalizeSeed(s: String) = (s.hashCode().toLong() and 0x7fffffffL).toInt()
