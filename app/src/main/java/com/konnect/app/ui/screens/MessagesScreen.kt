package com.konnect.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.core.RemoteFeature
import com.konnect.app.ui.screens.messages.Blocker
import com.konnect.app.ui.screens.messages.MessagesActions
import com.konnect.app.ui.screens.messages.MessagesContent
import com.konnect.app.ui.screens.messages.MessagesUi

/** The other phone's text messages. */
@Composable
fun MessagesScreen() {
    val app = KonnectApp.instance
    val viewer = app.smsViewer
    val link by app.connection.state.collectAsStateWithLifecycle()
    val status by app.connection.remoteStatus.collectAsStateWithLifecycle()
    val features by app.remoteViewer.featureStates.collectAsStateWithLifecycle()
    val threads by viewer.threads.collectAsStateWithLifecycle()
    val messages by viewer.messages.collectAsStateWithLifecycle()
    val sending by viewer.sending.collectAsStateWithLifecycle()
    val loading by viewer.loading.collectAsStateWithLifecycle()
    val loadingThreads by viewer.loadingThreads.collectAsStateWithLifecycle()
    val loaded by viewer.loaded.collectAsStateWithLifecycle()

    val connected = link as? LinkState.Connected
    val peer = connected?.name ?: "your phone"
    val waiting = features[RemoteFeature.MESSAGES]?.takeIf { !it.active }

    val blocker = when {
        connected == null -> Blocker("Not connected", "Connect to your phone to read and send texts.", canRetry = false)
        status?.caps?.sms == false ->
            Blocker("Messages isn't allowed yet", "Allow Messages permission in Konnect on $peer (Settings → Permissions).", canRetry = true)
        waiting != null && !loaded ->
            Blocker("Waiting for permission", waiting.message.ifBlank { "Waiting for permission…" }, canRetry = true)
        else -> null
    }

    // Fetch the conversation list whenever the tab opens on a usable link.
    LaunchedEffect(connected != null, status?.caps?.sms) {
        if (connected != null && status?.caps?.sms != false) viewer.refreshThreads()
    }

    val actions = remember(viewer) {
        MessagesActions(
            onRefresh = viewer::refreshThreads,
            onOpen = viewer::openThread,
            onClose = viewer::closeThread,
            onSend = viewer::send,
            onNewConversation = viewer::newConversation,
            onRetry = viewer::retry,
        )
    }

    MessagesContent(
        ui = MessagesUi(
            peerName = peer,
            blocker = blocker,
            threads = threads,
            messages = messages,
            sending = sending,
            loadingList = loading,
            loadingThreads = loadingThreads,
            now = System.currentTimeMillis(),
        ),
        actions = actions,
    )
}
