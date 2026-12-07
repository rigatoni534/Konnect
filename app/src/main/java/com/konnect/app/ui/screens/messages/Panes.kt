package com.konnect.app.ui.screens.messages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(380.dp).fillMaxHeight()) {
                    ThreadListPane(ui, selected, select, actions)
                }
                VerticalRule()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (thread != null) {
                        ConversationPane(ui, thread, actions, onBack = null)
                    } else {
                        PickAConversation()
                    }
                }
            }
        } else if (thread == null) {
            ThreadListPane(ui, selected, select, actions)
        } else {
            BackHandler { select(null) }
            ConversationPane(ui, thread, actions, onBack = { select(null) })
        }
    }
}

@Composable
private fun VerticalRule() {
    Box(Modifier.fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

// ====================================================================== thread list

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThreadListPane(ui: MessagesUi, selected: Long?, select: (Long?) -> Unit, actions: MessagesActions) {
    var composing by remember { mutableStateOf(false) }
    ScreenScaffold(
        title = "Messages",
        subtitle = ui.peerName,
        actions = {
            IconButton(onClick = actions.onRefresh) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { composing = true },
                icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                text = { Text("New message") },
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
                    LoadingIndicator()
                }
                ui.threads.isEmpty() -> EmptyState(
                    "No conversations", "Texts on ${ui.peerName} show up here. Start one with New message.",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    itemsIndexed(ui.threads, key = { _, t -> t.threadId }) { i, t ->
                        ThreadRow(
                            t, ui.now, selected == t.threadId,
                            ListItemDefaults.segmentedShapes(i, ui.threads.size),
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
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = segmentedColors().let {
            if (selected) it.copy(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest) else it
        },
        modifier = modifier.semantics { if (unread) contentDescription = "Unread conversation with $title" },
        leadingContent = { ContactAvatar(seed = t.address, label = t.name, size = 44.dp) },
        supportingContent = {
            Text(
                t.snippet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    formatListTime(t.date, now),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                )
                if (unread) {
                    Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
            }
        },
    ) {
        Text(
            title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun NewMessageDialog(onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var number by remember { mutableStateOf("") }
    val valid = number.count { it.isDigit() } >= 3
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New message") },
        text = {
            OutlinedTextField(
                value = number,
                onValueChange = { number = it.filter { c -> c.isDigit() || c in "+-() ." } },
                label = { Text("Phone number") },
                singleLine = true,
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
private fun ConversationPane(ui: MessagesUi, thread: SmsThread, actions: MessagesActions, onBack: (() -> Unit)?) {
    val messages = ui.messages[thread.threadId].orEmpty()
    val rows = remember(messages, ui.sending, ui.now) { buildChatRows(messages, ui.sending, ui.now) }
    val listState = rememberLazyListState()
    LaunchedEffect(thread.threadId) { if (rows.isNotEmpty()) listState.scrollToItem(rows.lastIndex) }
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex) }
    val title = thread.name.ifBlank { thread.address }

    Scaffold(
        modifier = Modifier.imePadding(),
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (thread.name.isNotBlank()) {
                            Text(
                                thread.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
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
                windowInsets = WindowInsets(0),
            )
        },
        bottomBar = { InputBar { text -> actions.onSend(thread.address, text) } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (rows.isEmpty()) {
                if (thread.threadId in ui.loadingThreads) LoadingIndicator()
                else EmptyState("No messages yet", "Say hello to $title.")
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(rows.size, key = { rows[it].key }) { i ->
                        when (val row = rows[i]) {
                            is ChatRow.Day -> DayHeader(row.label)
                            is ChatRow.Bubble -> BubbleRow(row) { id -> actions.onRetry(id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
}

@Composable
private fun BubbleRow(row: ChatRow.Bubble, onRetry: (Long) -> Unit) {
    val sms = row.sms
    val out = sms.outgoing
    val failed = row.send?.state == SendState.FAILED
    val colors = MaterialTheme.colorScheme
    val bubbleColor by animateColorAsState(
        when {
            failed -> colors.errorContainer
            out -> colors.primaryContainer
            else -> colors.surfaceContainerHigh
        },
        label = "bubble",
    )
    val big = 20.dp
    val small = 5.dp
    // The side the tail is on gets the small corners, but only inside a run of messages.
    val shape: Shape = if (out) {
        RoundedCornerShape(big, if (row.first) big else small, if (row.last) big else small, big)
    } else {
        RoundedCornerShape(if (row.first) big else small, big, big, if (row.last) big else small)
    }
    Column(
        Modifier.fillMaxWidth().padding(top = if (row.first) 8.dp else 0.dp),
        horizontalAlignment = if (out) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = shape,
            color = bubbleColor,
            contentColor = if (failed) colors.onErrorContainer else if (out) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.widthIn(max = 480.dp)
                .let { if (failed) it.clickable { onRetry(-sms.id) } else it },
        ) {
            Text(sms.body, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        }
        val status = when (row.send?.state) {
            SendState.SENDING -> "Sending…"
            SendState.FAILED -> "Not sent. Tap to retry"
            SendState.SENT -> "Sent"
            null -> if (row.last) row.time else null
        }
        if (status != null) {
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InputBar(onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val canSend = text.isNotBlank()
    // The send button is a circle while idle and morphs to a squircle-ish cookie when ready.
    val shape = if (canSend) MaterialShapes.Cookie9Sided.toShape() else CircleShape
    Surface(color = MaterialTheme.colorScheme.surface) {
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
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}

// ====================================================================== states & pieces

@Composable
private fun PickAConversation() {
    EmptyState("Pick a conversation", "Choose a chat on the left, or start a new message.")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Surface(
            shape = MaterialShapes.SoftBurst.toShape(),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(104.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.Chat, null, Modifier.size(44.dp)) }
        }
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BlockerPane(peerName: String, blocker: Blocker, loading: Boolean, onRetry: () -> Unit) {
    ScreenScaffold("Messages", peerName) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(104.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.LockOpen, null, Modifier.size(44.dp))
                }
            }
            Text(blocker.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                blocker.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
            if (blocker.canRetry) {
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
