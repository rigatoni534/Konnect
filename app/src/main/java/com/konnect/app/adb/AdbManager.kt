package com.konnect.app.adb

import android.content.Context
import android.os.Build
import com.konnect.app.core.DeviceKind
import com.konnect.app.core.Prefs
import com.konnect.app.service.Alerts
import com.konnect.app.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.runBlocking

/**
 * Owns Konnect's ADB connections:
 *  - [self]: this device's own adbd via Wireless debugging (Android 11+ phones/tablets).
 *  - [other]: optional direct connection to the paired device's Wireless debugging port.
 */
class AdbManager(private val context: Context, private val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val self = AdbClient(context, "127.0.0.1", "This device")

    private val _other = MutableStateFlow<AdbClient?>(null)
    val other: StateFlow<AdbClient?> = _other.asStateFlow()

    private val _pairingStatus = MutableStateFlow<String?>(null)
    /** Human readable progress of the notification-based pairing flow. */
    val pairingStatus: StateFlow<String?> = _pairingStatus.asStateFlow()

    /** Wireless debugging exists on Android 11+; Android apps on ChromeOS can't reach the host's adbd. */
    val selfSupported: Boolean = Build.VERSION.SDK_INT >= 30 && prefs.kind != DeviceKind.CHROMEBOOK

    val selfConnected: Boolean get() = self.isConnected

    private var pairJob: Job? = null
    @Volatile private var pendingPairPort: Int? = null

    /** Reconnects quietly if this device was paired before. */
    fun autoConnect() {
        if (!selfSupported || !prefs.adbPaired || self.isConnected) return
        scope.launch { self.connect() }
    }

    /**
     * Starts the pairing flow: waits for the "Pair device with pairing code" dialog to appear
     * (found via mDNS), then shows a notification where the user types the code.
     */
    fun startPairingFlow() {
        pairJob?.cancel()
        pairJob = scope.launch {
            _pairingStatus.value = "Open Developer options → Wireless debugging → Pair device with pairing code"
            Alerts.adbPairingWaiting(context)
            val port = self.discoverPairingPort()
            if (port == null) {
                _pairingStatus.value = "Didn't find the pairing dialog. Try again, or enter the port and code manually."
                Notifications.cancel(context, Alerts.ID_ADB_PAIR)
                return@launch
            }
            pendingPairPort = port
            _pairingStatus.value = "Pairing dialog found. Type the 6-digit code in Konnect's notification."
            Alerts.adbPairingEnterCode(context)
        }
    }

    /** Called from the notification's inline reply. */
    fun submitPairingCode(code: String) {
        val port = pendingPairPort ?: return
        Alerts.adbPairingInProgress(context)
        scope.launch { pairSelf(port, code.filter(Char::isDigit)) }
    }

    suspend fun pairSelf(port: Int, code: String): Result<Unit> {
        _pairingStatus.value = "Pairing…"
        val r = self.pair(port, code).onSuccess {
            prefs.adbPaired = true
            pendingPairPort = null
            // adbd can take a moment to advertise its connect port after pairing.
            repeat(3) { attempt ->
                if (self.connect().isSuccess) return@onSuccess
                kotlinx.coroutines.delay(1_500L * (attempt + 1))
            }
        }
        _pairingStatus.value = r.fold(
            { if (self.isConnected) "Paired and connected ✓" else "Paired ✓ Connecting…" },
            { "Pairing failed: ${it.message}" },
        )
        Alerts.adbPairingResult(context, r.isSuccess, r.exceptionOrNull()?.message)
        return r
    }

    suspend fun connectSelf(): Result<Unit> = self.connect()

    suspend fun forgetSelf() {
        prefs.adbPaired = false
        self.disconnect()
    }

    /** Direct ADB to the other device (pairs first when a code is given). */
    suspend fun connectOther(host: String, connectPort: Int?, pairPort: Int?, code: String?): Result<AdbClient> {
        val client = _other.value?.takeIf { it.label == host } ?: AdbClient(context, host, host)
        _other.value = client
        if (pairPort != null && !code.isNullOrBlank()) client.pair(pairPort, code).onFailure { return Result.failure(it) }
        return client.connect(connectPort).map { client }
    }

    /**
     * Looks for [hostHint]'s Wireless debugging on the network (any other device if blank).
     * The pairing port only exists while "Pair device with pairing code" is open there.
     */
    suspend fun findPeerPorts(hostHint: String?, timeoutMs: Long = 15_000): PeerPorts = coroutineScope {
        val pair = async { AdbDiscovery.find(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING, hostHint, timeoutMs) }
        val conn = async { AdbDiscovery.find(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT, hostHint, timeoutMs) }
        val p = pair.await()
        val c = conn.await()
        PeerPorts(host = p?.host ?: c?.host, pairPort = p?.port, connectPort = c?.port)
    }

    data class PeerPorts(val host: String?, val pairPort: Int?, val connectPort: Int?)

    fun disconnectOther() {
        val c = _other.value ?: return
        _other.value = null
        scope.launch { c.disconnect() }
    }

    /** Runs a shell command on this device. Blocking helper for non-coroutine callers. */
    fun shellBlocking(command: String): ShellResult = runBlocking(Dispatchers.IO) { self.shell(command) }
}
