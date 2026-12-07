package com.konnect.app.telephony

import android.content.Context
import com.konnect.app.KonnectApp
import com.konnect.app.core.Packet
import com.konnect.app.core.Sms
import com.konnect.app.core.SmsThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SendState { SENDING, SENT, FAILED }

data class SendInfo(val state: SendState, val error: String = "")

/**
 * Shows the other phone's text messages here.
 *
 * Optimistic outgoing bubbles live in [messages] with a negative id (`-sendId`); their status is in
 * [sending] under `sendId`. They are replaced by the real message when the phone reports it.
 */
class SmsViewer(
    @Suppress("unused") private val context: Context,
    private val out: (Packet) -> Unit = { KonnectApp.instance.connection.sendPacket(it) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()

    private val _unread = MutableStateFlow(0)
    /** Unread conversations, for the Messages tab badge. */
    val unread: StateFlow<Int> = _unread.asStateFlow()

    private val _threads = MutableStateFlow<List<SmsThread>>(emptyList())
    val threads: StateFlow<List<SmsThread>> = _threads.asStateFlow()

    private val _messages = MutableStateFlow<Map<Long, List<Sms>>>(emptyMap())
    val messages: StateFlow<Map<Long, List<Sms>>> = _messages.asStateFlow()

    private val _loading = MutableStateFlow(false)
    /** The conversation list is being fetched. */
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _loadingThreads = MutableStateFlow<Set<Long>>(emptySet())
    /** Conversations whose messages are being fetched. */
    val loadingThreads: StateFlow<Set<Long>> = _loadingThreads.asStateFlow()

    private val _sending = MutableStateFlow<Map<Long, SendInfo>>(emptyMap())
    /** Status of each text sent from here, by send id. */
    val sending: StateFlow<Map<Long, SendInfo>> = _sending.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** The phone has answered with a conversation list at least once on this link. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var openThreadId: Long? = null
    private val loadedThreads = HashSet<Long>()
    /** Thread -> date up to which the user has read it here (the phone can't be told). */
    private val readUpTo = HashMap<Long, Long>()
    private var lastSendId = 0L
    private var listTimeout: Job? = null
    private val threadTimeouts = HashMap<Long, Job>()
    private val sendTimeouts = HashMap<Long, Job>()

    // ------------------------------------------------------------------ actions

    fun refreshThreads() {
        _loading.value = true
        listTimeout?.cancel()
        listTimeout = scope.launch { delay(LOAD_TIMEOUT); _loading.value = false }
        out(Packet.SmsThreadsRequest())
    }

    /** The user opened a conversation: show what we have and fetch the latest. */
    fun openThread(threadId: Long) {
        synchronized(lock) {
            openThreadId = threadId
            markRead(threadId)
        }
        if (threadId < 0) return // a conversation that only exists here so far
        _loadingThreads.update { it + threadId }
        threadTimeouts.remove(threadId)?.cancel()
        threadTimeouts[threadId] = scope.launch { delay(LOAD_TIMEOUT); _loadingThreads.update { it - threadId } }
        out(Packet.SmsMessagesRequest(threadId))
    }

    fun closeThread() {
        synchronized(lock) { openThreadId = null }
    }

    /**
     * Sends [body] to [address] and returns the conversation it belongs to, or null when there's
     * nothing to send.
     */
    fun send(address: String, body: String): Long? {
        val text = body.trim()
        val to = address.trim()
        if (text.isEmpty() || to.isEmpty()) return null
        val id: Long
        val threadId: Long
        synchronized(lock) {
            id = nextSendId()
            threadId = ensureThread(to)
            addPending(id, threadId, to, text)
        }
        startSend(id, to, text)
        return threadId
    }

    /** Sends again a text that failed. */
    fun retry(sendId: Long) {
        val m = synchronized(lock) {
            _messages.value.values.flatten().firstOrNull { it.id == -sendId } ?: return
        }
        _sending.update { it + (sendId to SendInfo(SendState.SENDING)) }
        startSend(sendId, m.address, m.body)
    }

    /** Opens (creating it locally if needed) the conversation with [address]. */
    fun newConversation(address: String): Long = synchronized(lock) { ensureThread(address.trim()) }

    private fun startSend(id: Long, address: String, body: String) {
        sendTimeouts.remove(id)?.cancel()
        sendTimeouts[id] = scope.launch {
            delay(SEND_TIMEOUT)
            _sending.update { m ->
                if (m[id]?.state == SendState.SENDING) m + (id to SendInfo(SendState.FAILED, "No response from the phone")) else m
            }
        }
        out(Packet.SmsSend(id, address, body))
    }

    fun onDisconnected() {
        synchronized(lock) {
            listTimeout?.cancel()
            threadTimeouts.values.forEach { it.cancel() }
            sendTimeouts.values.forEach { it.cancel() }
            threadTimeouts.clear()
            sendTimeouts.clear()
            openThreadId = null
            loadedThreads.clear()
            readUpTo.clear()
            _threads.value = emptyList()
            _messages.value = emptyMap()
            _sending.value = emptyMap()
            _loadingThreads.value = emptySet()
            _loading.value = false
            _loaded.value = false
            _unread.value = 0
        }
    }

    /** SmsThreads / SmsMessages / SmsSendResult / SmsReceived from the phone. */
    fun onPacket(p: Packet, peer: String) {
        when (p) {
            is Packet.SmsThreads -> onThreads(p.threads)
            is Packet.SmsMessages -> onMessages(p.threadId, p.messages)
            is Packet.SmsSendResult -> onSendResult(p)
            is Packet.SmsReceived -> onReceived(p.sms)
            else -> Unit
        }
    }

    // ------------------------------------------------------------------ reducers

    private fun onThreads(incoming: List<SmsThread>) = synchronized(lock) {
        listTimeout?.cancel()
        _loading.value = false
        _loaded.value = true
        val real = incoming.map { t -> if (isReadHere(t)) t.copy(unread = false) else t }
        // Keep conversations we started here that the phone doesn't know yet.
        val virtual = _threads.value.filter { v ->
            v.threadId < 0 && real.none { sameAddress(it.address, v.address) } &&
                _messages.value[v.threadId].orEmpty().isNotEmpty()
        }
        // A conversation we created locally now exists on the phone: move its messages.
        _threads.value.filter { it.threadId < 0 }.forEach { v ->
            real.firstOrNull { sameAddress(it.address, v.address) }?.let { migrate(v.threadId, it.threadId) }
        }
        setThreads((real + virtual).sortedByDescending { it.date })
    }

    private fun onMessages(threadId: Long, incoming: List<Sms>) = synchronized(lock) {
        threadTimeouts.remove(threadId)?.cancel()
        _loadingThreads.update { it - threadId }
        loadedThreads += threadId
        val pending = _messages.value[threadId].orEmpty().filter { it.id < 0 }
        val stillPending = pending.filter { pm -> incoming.none { matches(pm, it) } }
        pending.filter { it !in stillPending }.forEach { dropSending(-it.id) }
        val merged = (incoming + stillPending).sortedWith(compareBy({ it.date }, { it.id }))
        _messages.update { it + (threadId to merged) }
        if (openThreadId == threadId) merged.lastOrNull { !it.outgoing }?.let { markRead(threadId) }
    }

    private fun onSendResult(r: Packet.SmsSendResult) = synchronized(lock) {
        sendTimeouts.remove(r.id)?.cancel()
        _sending.update { m ->
            if (r.id !in m) m
            else m + (r.id to if (r.ok) SendInfo(SendState.SENT) else SendInfo(SendState.FAILED, r.message))
        }
    }

    private fun onReceived(sms: Sms) = synchronized(lock) {
        var threadId = sms.threadId
        var thread = _threads.value.firstOrNull { it.threadId == threadId }
        if (thread == null) {
            thread = _threads.value.firstOrNull { sameAddress(it.address, sms.address) }
            if (thread != null) {
                if (thread.threadId < 0 && threadId > 0) migrate(thread.threadId, threadId) else threadId = thread.threadId
                thread = _threads.value.firstOrNull { it.threadId == threadId }
            }
        }
        if (threadId == 0L) threadId = virtualId(sms.address)
        val msg = sms.copy(threadId = threadId)

        // Replace the optimistic bubble for a message we sent from here.
        if (msg.outgoing) {
            _messages.value[threadId].orEmpty().firstOrNull { it.id < 0 && matches(it, msg) }?.let {
                dropSending(-it.id)
                _messages.update { all -> all + (threadId to all[threadId].orEmpty().filter { m -> m.id != it.id }) }
            }
        }
        if (threadId in loadedThreads) {
            _messages.update { all ->
                val list = all[threadId].orEmpty()
                if (list.any { it.id == msg.id }) all
                else all + (threadId to (list + msg).sortedWith(compareBy({ it.date }, { it.id })))
            }
        }

        val open = openThreadId == threadId
        val updated = SmsThread(
            threadId = threadId,
            address = thread?.address ?: msg.address,
            name = msg.name.ifBlank { thread?.name.orEmpty() },
            snippet = if (thread == null || msg.date >= thread.date) msg.body else thread.snippet,
            date = maxOf(msg.date, thread?.date ?: 0L),
            unread = (thread?.unread ?: false) || (!msg.outgoing && !open),
        ).let { if (open && !msg.outgoing) it.copy(unread = false) else it }
        if (open) readUpTo[threadId] = updated.date
        setThreads(listOf(updated) + _threads.value.filter { it.threadId != threadId })
    }

    // ------------------------------------------------------------------ helpers (call under lock)

    private fun setThreads(list: List<SmsThread>) {
        _threads.value = list
        _unread.value = list.count { it.unread }
    }

    private fun isReadHere(t: SmsThread) = (readUpTo[t.threadId] ?: -1L) >= t.date

    private fun markRead(threadId: Long) {
        val t = _threads.value.firstOrNull { it.threadId == threadId } ?: return
        readUpTo[threadId] = t.date
        if (t.unread) setThreads(_threads.value.map { if (it.threadId == threadId) it.copy(unread = false) else it })
    }

    private fun nextSendId(): Long {
        lastSendId = maxOf(lastSendId + 1, clock())
        return lastSendId
    }

    private fun virtualId(address: String) = -(1L + (normalizeAddress(address).hashCode().toLong() and 0x7fffffffL))

    /** The thread for [address], creating a local one when there is none. */
    private fun ensureThread(address: String): Long {
        _threads.value.firstOrNull { sameAddress(it.address, address) }?.let { return it.threadId }
        val id = virtualId(address)
        setThreads(listOf(SmsThread(id, address, "", "", clock(), false)) + _threads.value)
        loadedThreads += id
        return id
    }

    private fun addPending(id: Long, threadId: Long, address: String, body: String) {
        val now = clock()
        val name = _threads.value.firstOrNull { it.threadId == threadId }?.name.orEmpty()
        val sms = Sms(-id, threadId, address, body, now, outgoing = true, read = true, name = name)
        _messages.update { all -> all + (threadId to (all[threadId].orEmpty() + sms)) }
        _sending.update { it + (id to SendInfo(SendState.SENDING)) }
        val t = _threads.value.firstOrNull { it.threadId == threadId }
        if (t != null) {
            setThreads(listOf(t.copy(snippet = body, date = now)) + _threads.value.filter { it.threadId != threadId })
        }
    }

    private fun dropSending(sendId: Long) {
        sendTimeouts.remove(sendId)?.cancel()
        _sending.update { it - sendId }
    }

    /** Same text from the same person at about the same time: our optimistic bubble vs the real one. */
    private fun matches(pending: Sms, real: Sms) =
        real.outgoing && pending.body == real.body && sameAddress(pending.address, real.address) &&
            real.date >= pending.date - 120_000

    /** Moves a local conversation's state to the phone's thread [to]. */
    private fun migrate(from: Long, to: Long) {
        if (from == to) return
        val moved = _messages.value[from].orEmpty().map { it.copy(threadId = to) }
        _messages.update { all ->
            val existing = all[to].orEmpty()
            (all - from) + (to to (existing + moved).sortedWith(compareBy({ it.date }, { it.id })))
        }
        if (openThreadId == from) openThreadId = to
        loadedThreads -= from
        loadedThreads += to
        setThreads(_threads.value.filter { it.threadId != from })
    }

    private companion object {
        const val LOAD_TIMEOUT = 8_000L
        const val SEND_TIMEOUT = 45_000L
    }
}
