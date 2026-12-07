package com.konnect.app.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.konnect.app.KonnectApp
import com.konnect.app.device.Controls
import com.konnect.app.device.DeviceMonitor
import com.konnect.app.service.Alerts
import com.konnect.app.service.NotificationMirrorService
import com.konnect.app.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "Konnect"

sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val target: String) : LinkState
    data class Pairing(
        val peerName: String,
        val peerKind: DeviceKind,
        val code: String,
        val localAccepted: Boolean,
    ) : LinkState
    data class Connected(
        val deviceId: String,
        val name: String,
        val kind: DeviceKind,
        val transport: TransportKind,
        /** The peer's [Hello.revision]: below [PROTOCOL_REVISION] it lacks the newest features. */
        val revision: Int = PROTOCOL_REVISION,
    ) : LinkState
}

data class ClipEvent(val text: String, val time: Long, val incoming: Boolean)

/**
 * Owns the single link between this device and its partner: listening on Wi-Fi and Bluetooth,
 * pairing, automatic reconnection, and routing of clipboard / notification / status / control
 * packets.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionManager(
    private val context: Context,
    private val prefs: Prefs,
    private val monitor: DeviceMonitor,
    private val controls: Controls,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendQueue = Dispatchers.IO.limitedParallelism(1)
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val commandIds = AtomicLong(1)

    val wifi = WifiTransport(context) { link -> scope.launch { runSession(link, outgoing = false) } }
    val bluetooth = BluetoothTransport(context) { link -> scope.launch { runSession(link, outgoing = false) } }

    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _remoteStatus = MutableStateFlow<DeviceStatus?>(null)
    val remoteStatus: StateFlow<DeviceStatus?> = _remoteStatus.asStateFlow()

    private val _remoteNotifications = MutableStateFlow<List<MirroredNotification>>(emptyList())
    val remoteNotifications: StateFlow<List<MirroredNotification>> = _remoteNotifications.asStateFlow()

    private val _lastClip = MutableStateFlow<ClipEvent?>(null)
    val lastClip: StateFlow<ClipEvent?> = _lastClip.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** One-off messages for snackbars (command results, errors). */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private inner class Session(
        val channel: SecureChannel,
        val link: RawLink,
        val peer: Hello,
        val outgoing: Boolean,
        val newKey: ByteArray?,
    ) {
        @Volatile var lastSeen = System.currentTimeMillis()
        @Volatile var localAccepted = false
        @Volatile var remoteAccepted = false
        @Volatile var closed = false
        /** True when the link ended on purpose (Bye / Disconnect), not by going out of range. */
        @Volatile var graceful = false
        val startedAt = System.currentTimeMillis()

        fun close() {
            if (closed) return
            closed = true
            channel.close()
        }
    }

    @Volatile private var active: Session? = null
    @Volatile private var pairing: Session? = null
    @Volatile private var lastSyncedClip: String? = null
    private var jobs = mutableListOf<Job>()
    @Volatile private var autoConnecting = false

    // -----------------------------------------------------------------------------------------
    // Lifecycle
    // -----------------------------------------------------------------------------------------

    fun start() {
        if (jobs.isNotEmpty()) return
        monitor.start()
        jobs += scope.launch { applyTransportSettings() }
        // Push our status whenever it changes.
        jobs += scope.launch {
            monitor.status.collect { s -> if (s.batteryPercent >= 0) send(Packet.Status(s)) }
        }
        // React to settings changes.
        jobs += scope.launch {
            prefs.settings.collect { applyTransportSettings() }
        }
        // Keep-alive and dead-link detection.
        jobs += scope.launch {
            while (isActive) {
                delay(20_000)
                val s = active ?: continue
                if (System.currentTimeMillis() - s.lastSeen > 65_000) {
                    Log.i(TAG, "Link timed out")
                    s.close()
                } else send(Packet.Ping(System.currentTimeMillis()))
            }
        }
        // Automatic reconnection to paired devices over Wi-Fi first, then Bluetooth.
        jobs += scope.launch {
            delay(1_500)
            while (isActive) {
                if (active == null && pairing == null && _state.value !is LinkState.Connecting) {
                    applyTransportSettings()
                    autoReconnect()
                }
                delay(if (active == null) 12_000 else 30_000)
            }
        }
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        active?.let { s -> runCatching { s.channel.send(Packet.Bye) }; s.close() }
        pairing?.close()
        wifi.stop()
        bluetooth.stop()
        monitor.stop()
    }

    private fun applyTransportSettings() {
        val s = prefs.settings.value
        if (s.wifiTransport) runCatching { wifi.start(prefs.identity()) } else wifi.stop()
        if (s.bluetoothTransport) runCatching { bluetooth.start() } else bluetooth.stop()
    }

    private suspend fun autoReconnect() {
        if (autoConnecting) return
        autoConnecting = true
        try {
            val settings = prefs.settings.value
            for (d in prefs.paired.value) {
                if (active != null) return
                val candidates = buildList {
                    if (settings.wifiTransport) {
                        wifi.found.value.firstOrNull { it.deviceId == d.deviceId }?.let { add(it.host!! to it.port!!) }
                        if (d.lastHost != null) add(d.lastHost to (d.lastPort ?: KONNECT_PORT))
                    }
                }.distinct()
                for ((host, port) in candidates) {
                    val link = runCatching { wifi.connect(host, port) }.getOrNull() ?: continue
                    scope.launch { runSession(link, outgoing = true, quiet = true) }
                    return
                }
                val bt = d.lastBluetoothAddress
                if (settings.bluetoothTransport && bt != null && bluetooth.hasPermission()) {
                    val link = runCatching { bluetooth.connect(bt) }.getOrNull() ?: continue
                    scope.launch { runSession(link, outgoing = true, quiet = true) }
                    return
                }
            }
        } finally {
            delay(500)
            autoConnecting = false
        }
    }

    // -----------------------------------------------------------------------------------------
    // Connecting & pairing
    // -----------------------------------------------------------------------------------------

    fun connect(target: DiscoveredDevice) {
        scope.launch {
            disconnectInternal()
            _state.value = LinkState.Connecting(target.name)
            val link = runCatching {
                when (target.transport) {
                    TransportKind.WIFI -> wifi.connect(target.host!!, target.port ?: KONNECT_PORT)
                    TransportKind.BLUETOOTH -> bluetooth.connect(target.bluetoothAddress!!)
                }
            }.getOrElse {
                _state.value = LinkState.Idle
                _messages.tryEmit(
                    "Couldn't reach ${target.name}. Make sure Konnect is open on it" +
                        if (target.transport == TransportKind.BLUETOOTH) " and Bluetooth is on." else " and it's on the same Wi-Fi."
                )
                return@launch
            }
            runSession(link, outgoing = true)
        }
    }

    fun connectManual(host: String, port: Int = KONNECT_PORT) =
        connect(DiscoveredDevice(null, host, null, TransportKind.WIFI, host = host, port = port))

    fun respondToPairing(accept: Boolean) {
        val s = pairing ?: return
        scope.launch(sendQueue) {
            runCatching { s.channel.send(Packet.PairDecision(accept)) }
            if (!accept) {
                s.close()
                return@launch
            }
            s.localAccepted = true
            (_state.value as? LinkState.Pairing)?.let { _state.value = it.copy(localAccepted = true) }
            maybeCompletePairing(s)
        }
    }

    fun disconnect() {
        scope.launch { disconnectInternal() }
    }

    fun forget(deviceId: String) {
        prefs.forget(deviceId)
        if (active?.peer?.deviceId == deviceId) disconnect()
    }

    private fun disconnectInternal() {
        active?.let { s ->
            s.graceful = true
            runCatching { s.channel.send(Packet.Bye) }
            s.close()
        }
        pairing?.close()
    }

    private fun runSession(link: RawLink, outgoing: Boolean, quiet: Boolean = false) {
        val channel = SecureChannel(link.input, link.output, link.closeable)
        (link.closeable as? Socket)?.soTimeout = 15_000
        val watchdog = scope.launch {
            delay(20_000)
            channel.close() // handshake took too long
        }
        val hs = try {
            channel.handshake(prefs.identity(), prefs::keyFor)
        } catch (e: Exception) {
            Log.w(TAG, "Handshake failed", e)
            channel.close()
            if (_state.value is LinkState.Connecting && active == null) _state.value = LinkState.Idle
            if (!quiet && outgoing) _messages.tryEmit(e.message ?: "Connection failed")
            return
        } finally {
            watchdog.cancel()
        }
        (link.closeable as? Socket)?.soTimeout = 0

        val session = Session(channel, link, hs.peer, outgoing, hs.newLongTermKey)
        if (hs.verificationCode != null) {
            synchronized(lock) {
                if (pairing != null || (active != null && active?.peer?.deviceId != hs.peer.deviceId)) {
                    session.close()
                    return
                }
                pairing = session
            }
            _state.value = LinkState.Pairing(hs.peer.name, hs.peer.kind, hs.verificationCode, localAccepted = false)
            if (!KonnectApp.instance.isInForeground) {
                Notifications.pairingRequest(context, hs.peer.name, hs.verificationCode)
            }
            scope.launch {
                delay(120_000)
                if (pairing === session) session.close()
            }
        } else if (!activate(session)) {
            return
        }
        readLoop(session)
    }

    private fun maybeCompletePairing(s: Session) {
        if (!(s.localAccepted && s.remoteAccepted) || pairing !== s) return
        prefs.upsertPaired(
            PairedDevice(
                deviceId = s.peer.deviceId,
                name = s.peer.name,
                kind = s.peer.kind,
                key = s.newKey!!.b64(),
            )
        )
        Notifications.cancel(context, Notifications.ID_PAIRING)
        activate(s)
        _messages.tryEmit("Paired with ${s.peer.name}")
    }

    /** Makes [s] the active link. Resolves races when both devices dial each other at once. */
    private fun activate(s: Session): Boolean {
        synchronized(lock) {
            val cur = active
            if (cur != null && cur !== s) {
                if (cur.peer.deviceId != s.peer.deviceId) {
                    s.close()
                    return false
                }
                // Duplicate link to the same device: both sides keep the one dialed by the lower id.
                fun initiator(x: Session) = if (x.outgoing) prefs.deviceId else x.peer.deviceId
                if (initiator(s) >= initiator(cur)) {
                    s.close()
                    return false
                }
                active = s
                cur.close()
            } else {
                active = s
            }
            if (pairing === s) pairing = null
        }
        val peer = s.peer
        _state.value = LinkState.Connected(peer.deviceId, peer.name, peer.kind, s.link.kind, peer.revision)
        prefs.updatePaired(peer.deviceId) {
            when (s.link.kind) {
                TransportKind.WIFI -> it.copy(
                    name = peer.name,
                    lastHost = s.link.host ?: it.lastHost,
                    lastPort = s.link.port ?: it.lastPort ?: KONNECT_PORT,
                )
                TransportKind.BLUETOOTH -> it.copy(name = peer.name, lastBluetoothAddress = s.link.bluetoothAddress)
            }
        }
        monitor.refresh()
        send(Packet.Status(monitor.status.value))
        sendNotificationSnapshot()
        if (peer.revision >= 3) {
            runCatching { app.nowPlayingHost.onConnected() }
            runCatching { app.calls.onConnected() }
            runCatching { app.smsHost.onConnected() }
        }
        return true
    }

    private fun readLoop(s: Session) {
        try {
            while (!s.closed) {
                val p = s.channel.receive()
                s.lastSeen = System.currentTimeMillis()
                if (p != null) handle(s, p) // null: a packet from a newer Konnect we don't know
            }
        } catch (e: KeyMismatchException) {
            if (!s.closed) _messages.tryEmit(e.message!!)
        } catch (e: Exception) {
            Log.i(TAG, "Link closed: ${e.message}")
        } finally {
            s.close()
            onSessionEnded(s)
        }
    }

    private fun onSessionEnded(s: Session) {
        var wasActive = false
        synchronized(lock) {
            if (active === s) {
                active = null
                wasActive = true
            }
            if (pairing === s) pairing = null
        }
        if (wasActive || _state.value is LinkState.Pairing && active == null) {
            if (wasActive) {
                _messages.tryEmit("Disconnected from ${s.peer.name}")
                _remoteNotifications.value.forEach { Notifications.cancelMirrored(context, it.key) }
                _remoteNotifications.value = emptyList()
                _remoteStatus.value = null
                app.remoteHost.stopAll()
                app.remoteViewer.reset()
                listOf(
                    app.transfers::onDisconnected, app.galleryViewer::onDisconnected,
                    app.smsHost::onDisconnected, app.smsViewer::onDisconnected, app.calls::onDisconnected,
                    app.nowPlayingHost::onDisconnected, app.nowPlaying::onDisconnected,
                ).forEach { runCatching { it() } }
                // Device watch: warn if the other device vanished and doesn't come back.
                if (!s.graceful && prefs.settings.value.watchLeftBehind &&
                    System.currentTimeMillis() - s.startedAt > 60_000
                ) {
                    scope.launch {
                        delay(90_000)
                        if (active?.peer?.deviceId != s.peer.deviceId) Alerts.watchLeftBehind(context, s.peer.name)
                    }
                }
            }
            if (active == null) _state.value = LinkState.Idle
        }
        if (_state.value is LinkState.Connecting && active == null) _state.value = LinkState.Idle
    }

    // -----------------------------------------------------------------------------------------
    // Incoming packets
    // -----------------------------------------------------------------------------------------

    private fun handle(s: Session, p: Packet) {
        if (active !== s) {
            // Still pairing: the only thing we accept is the other side's decision.
            if (p is Packet.PairDecision) {
                if (!p.accepted) {
                    _messages.tryEmit("${s.peer.name} declined pairing")
                    s.close()
                } else {
                    s.remoteAccepted = true
                    maybeCompletePairing(s)
                }
            }
            return
        }
        val settings = prefs.settings.value
        when (p) {
            is Packet.Status -> {
                watchBattery(_remoteStatus.value, p.status)
                _remoteStatus.value = p.status
            }
            is Packet.Clipboard -> if (settings.clipboard) {
                lastSyncedClip = p.text
                _lastClip.value = ClipEvent(p.text, p.time, incoming = true)
                main.post {
                    runCatching {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Konnect", p.text))
                    }
                }
            }
            is Packet.NotificationPosted -> if (settings.notifications) {
                val n = p.notification
                _remoteNotifications.value = listOf(n) + _remoteNotifications.value.filterNot { it.key == n.key }.take(99)
                Notifications.showMirrored(context, s.peer.name, n)
            }
            is Packet.NotificationRemoved -> {
                _remoteNotifications.value = _remoteNotifications.value.filterNot { it.key == p.key }
                Notifications.cancelMirrored(context, p.key)
            }
            is Packet.DismissNotification -> NotificationMirrorService.dismiss(p.key)
            is Packet.Command -> {
                val result = if (settings.allowRemoteControl) {
                    val r = controls.execute(p.action, p.value)
                    Packet.CommandResult(p.id, p.action, r.ok, r.message)
                } else {
                    Packet.CommandResult(p.id, p.action, false, "Remote control is turned off on ${prefs.deviceName.value}")
                }
                send(result)
            }
            is Packet.CommandResult -> if (p.message.isNotBlank()) _messages.tryEmit(p.message)
            is Packet.Ping -> send(Packet.Pong(p.time))
            is Packet.Pong -> Unit
            is Packet.PairDecision -> Unit
            Packet.Bye -> {
                s.graceful = true
                s.close()
            }
            // Remote features: requests we serve…
            is Packet.ShellRequest -> remoteHost.onShell(p, s.peer.name)
            is Packet.ScreenStart -> remoteHost.onScreenStart(p, s.peer.name)
            Packet.ScreenStop -> remoteHost.onScreenStop()
            is Packet.ScreenInput -> remoteHost.onScreenInput(p)
            is Packet.CameraStart -> remoteHost.onCameraStart(p, s.peer.name)
            Packet.CameraStop -> remoteHost.onCameraStop()
            Packet.CameraTakePhoto -> remoteHost.onTakePhoto()
            // …and results of requests we made.
            is Packet.ShellResponse -> remoteViewer.onShellResponse(p)
            is Packet.ScreenFrame -> remoteViewer.onScreenFrame(p)
            is Packet.CameraFrame -> remoteViewer.onCameraFrame(p)
            is Packet.CameraPhoto -> remoteViewer.onPhoto(p, s.peer.name)
            is Packet.RemoteState -> remoteViewer.onRemoteState(p)

            // ---- Revision 3 ----
            is Packet.NotificationAction -> NotificationMirrorService.performAction(p.key, p.index, p.reply)
            is Packet.FileStart, is Packet.FileChunk, is Packet.FileEnd, is Packet.FileCancel ->
                app.transfers.onPacket(p, s.peer.name)
            is Packet.GalleryRequest, is Packet.GalleryFetch -> app.galleryHost.onPacket(p, s.peer.name)
            is Packet.GalleryPage -> app.galleryViewer.onPacket(p, s.peer.name)
            is Packet.SmsThreadsRequest, is Packet.SmsMessagesRequest, is Packet.SmsSend ->
                app.smsHost.onPacket(p, s.peer.name)
            is Packet.SmsThreads, is Packet.SmsMessages, is Packet.SmsSendResult, is Packet.SmsReceived ->
                app.smsViewer.onPacket(p, s.peer.name)
            is Packet.CallState -> app.calls.onCallState(p, s.peer.name)
            is Packet.NowPlaying, Packet.NowPlayingCleared -> if (settings.nowPlaying) app.nowPlaying.onPacket(p)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Outgoing API (safe to call from any thread)
    // -----------------------------------------------------------------------------------------

    private val app get() = KonnectApp.instance
    private val remoteHost get() = KonnectApp.instance.remoteHost
    private val remoteViewer get() = KonnectApp.instance.remoteViewer
    private val lossyInFlight = java.util.concurrent.atomic.AtomicInteger(0)

    private fun watchBattery(old: DeviceStatus?, new: DeviceStatus) {
        if (old == null || old.batteryPercent < 0 || new.batteryPercent < 0) return
        val s = prefs.settings.value
        if (s.watchLowBattery && !new.charging && old.batteryPercent > 15 && new.batteryPercent <= 15) {
            Alerts.watchBattery(context, "${new.name} battery low", "${new.batteryPercent}% left. Plug it in soon.")
        }
        if (s.watchCharged && new.charging && old.batteryPercent < 100 && new.batteryPercent >= 100) {
            Alerts.watchBattery(context, "${new.name} is fully charged", "You can unplug it now.")
        }
    }

    /** Sends any packet to the other device (no-op when disconnected). */
    fun sendPacket(p: Packet) = send(p)

    /**
     * For live video frames: drops the frame instead of queueing when the link is busy, so the
     * stream never falls behind. Returns false if the frame was dropped.
     */
    fun sendLossy(p: Packet): Boolean {
        val s = active ?: return false
        if (p.minRevision() > s.peer.revision) return false
        if (lossyInFlight.incrementAndGet() > 2) {
            lossyInFlight.decrementAndGet()
            return false
        }
        scope.launch(sendQueue) {
            try {
                s.channel.send(p)
            } catch (e: Exception) {
                s.close()
            } finally {
                lossyInFlight.decrementAndGet()
            }
        }
        return true
    }

    /** The other device's feature revision (0 when disconnected or older than Konnect 4.0). */
    val peerRevision: Int get() = active?.peer?.revision ?: 0

    /** True when connected to a device that understands packets from revision [rev]. */
    fun peerSupports(rev: Int): Boolean = active != null && peerRevision >= rev

    /** Kind of the current link (Wi-Fi or Bluetooth), or null when disconnected. */
    val transport: TransportKind? get() = active?.link?.kind

    /**
     * Sends [p] and suspends until it has been written, so large transfers stream with
     * backpressure instead of queueing everything in memory. Returns false when disconnected, when
     * the peer is too old for [p], or when the write failed (the link is then closed).
     */
    suspend fun sendAwait(p: Packet): Boolean {
        val s = active ?: return false
        if (p.minRevision() > s.peer.revision) return false
        return withContext(sendQueue) {
            if (s.closed) return@withContext false
            try {
                s.channel.send(p)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Send failed", e)
                s.close()
                false
            }
        }
    }

    private fun send(p: Packet) {
        val s = active ?: return
        if (p.minRevision() > s.peer.revision) return // the other device is too old for this
        scope.launch(sendQueue) {
            try {
                s.channel.send(p)
            } catch (e: Exception) {
                Log.w(TAG, "Send failed", e)
                s.close()
            }
        }
    }

    val isConnected: Boolean get() = active != null

    /** Shows a snackbar message in the app. */
    fun postMessage(message: String) {
        _messages.tryEmit(message)
    }

    fun sendCommand(action: Action, value: Float? = null) {
        if (active == null) {
            _messages.tryEmit("Not connected")
            return
        }
        send(Packet.Command(commandIds.getAndIncrement(), action, value))
    }

    /** Sends [text] as the other device's clipboard. Returns false if nothing was sent. */
    fun sendClipboard(text: String, auto: Boolean = false): Boolean {
        if (active == null || text.isEmpty()) return false
        if (!prefs.settings.value.clipboard) return false
        if (auto && text == lastSyncedClip) return false
        lastSyncedClip = text
        _lastClip.value = ClipEvent(text, System.currentTimeMillis(), incoming = false)
        send(Packet.Clipboard(text.take(500_000), System.currentTimeMillis()))
        if (!auto) _messages.tryEmit("Clipboard sent")
        return true
    }

    fun dismissRemoteNotification(key: String) {
        _remoteNotifications.value = _remoteNotifications.value.filterNot { it.key == key }
        Notifications.cancelMirrored(context, key)
        send(Packet.DismissNotification(key))
    }

    fun sendLocalNotification(n: MirroredNotification) {
        if (prefs.settings.value.notifications) send(Packet.NotificationPosted(n))
    }

    fun sendLocalNotificationRemoved(key: String) {
        if (prefs.settings.value.notifications) send(Packet.NotificationRemoved(key))
    }

    fun onNotificationListenerReady() {
        monitor.refresh()
        sendNotificationSnapshot()
    }

    private fun sendNotificationSnapshot() {
        if (!prefs.settings.value.notifications) return
        NotificationMirrorService.instance?.activeMirrorable()?.sortedBy { it.time }?.forEach {
            send(Packet.NotificationPosted(it))
        }
    }
}
