package com.konnect.app.ui.screens.messages

import com.konnect.app.core.Sms
import com.konnect.app.core.SmsThread
import com.konnect.app.telephony.SendInfo

/** Why the Messages tab can't show conversations right now. */
internal data class Blocker(val title: String, val message: String, val canRetry: Boolean)

/** Everything the Messages screen draws, so it can be rendered without a live connection. */
internal data class MessagesUi(
    val peerName: String,
    val blocker: Blocker? = null,
    val threads: List<SmsThread> = emptyList(),
    val messages: Map<Long, List<Sms>> = emptyMap(),
    val sending: Map<Long, SendInfo> = emptyMap(),
    val loadingList: Boolean = false,
    val loadingThreads: Set<Long> = emptySet(),
    val now: Long = System.currentTimeMillis(),
)

internal class MessagesActions(
    val onRefresh: () -> Unit = {},
    val onOpen: (Long) -> Unit = {},
    val onClose: () -> Unit = {},
    /** Sends [body] to [address]; returns the thread it landed in. */
    val onSend: (address: String, body: String) -> Long? = { _, _ -> null },
    val onNewConversation: (address: String) -> Long = { 0L },
    val onRetry: (sendId: Long) -> Unit = {},
)
