package com.konnect.app.adb

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import io.github.muntashirakon.adb.LocalServices
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

private const val TAG = "KonnectAdb"

/** The RSA key + self-signed certificate Konnect presents to adbd. Generated once. */
object AdbIdentity {
    private const val FILE = "adb_identity.p12"
    private val PASS = "konnect".toCharArray()
    @Volatile private var cached: Pair<PrivateKey, Certificate>? = null

    fun get(context: Context): Pair<PrivateKey, Certificate> = cached ?: synchronized(this) {
        cached ?: load(context).also { cached = it }
    }

    private fun load(context: Context): Pair<PrivateKey, Certificate> {
        val file = File(context.filesDir, FILE)
        val ks = KeyStore.getInstance("PKCS12")
        if (file.exists()) {
            runCatching {
                file.inputStream().use { ks.load(it, PASS) }
                val key = ks.getKey("adb", PASS) as PrivateKey
                return key to ks.getCertificate("adb")
            }.onFailure { Log.w(TAG, "Regenerating ADB identity", it) }
        }
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=Konnect")
        val now = System.currentTimeMillis()
        val holder = JcaX509v3CertificateBuilder(
            name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 30L * 365 * 86_400_000L), name, kp.public,
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(kp.private))
        val cert = JcaX509CertificateConverter().getCertificate(holder)
        ks.load(null, null)
        ks.setKeyEntry("adb", kp.private, PASS, arrayOf(cert))
        file.outputStream().use { ks.store(it, PASS) }
        return kp.private to cert
    }
}

private class KonnectAdbConnectionManager(private val context: Context, host: String) : AbsAdbConnectionManager() {
    init {
        setApi(Build.VERSION.SDK_INT)
        hostAddress = host
        setTimeout(10, TimeUnit.SECONDS)
    }
    override fun getPrivateKey(): PrivateKey = AdbIdentity.get(context).first
    override fun getCertificate(): Certificate = AdbIdentity.get(context).second
    override fun getDeviceName(): String = "Konnect"
}

data class ShellResult(val output: String, val exitCode: Int) {
    val ok get() = exitCode == 0
}

sealed interface AdbState {
    data object Disconnected : AdbState
    data object Connecting : AdbState
    data class Connected(val host: String, val port: Int) : AdbState
    data class Failed(val message: String) : AdbState
}

/**
 * An ADB client living inside Konnect. It can talk to this device's own adbd over Wireless
 * debugging (like running `adb` against yourself), which unlocks shell-level abilities such as
 * switching Wi-Fi/Bluetooth, mobile data, airplane mode, taking screenshots and injecting taps.
 * It can also connect to another device's Wireless debugging port.
 */
class AdbClient(private val context: Context, private val host: String, val label: String) {
    private var manager: KonnectAdbConnectionManager? = null
    private val lock = Mutex()

    private val _state = MutableStateFlow<AdbState>(AdbState.Disconnected)
    val state: StateFlow<AdbState> = _state.asStateFlow()

    val isConnected: Boolean get() = manager?.isConnected == true

    private fun mgr() = manager ?: KonnectAdbConnectionManager(context, host).also { manager = it }

    /** Pairs using the 6-digit code shown in Developer options → Wireless debugging → Pair device. */
    suspend fun pair(port: Int, code: String, pairHost: String = host): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(mgr().pair(pairHost, port, code.trim())) { "Pairing was rejected. Check the code and try again." }
        }.recoverCatching { throw IllegalStateException(friendlyPair(it), it) }
            .onFailure { Log.w(TAG, "ADB pairing failed", it) }
    }

    private fun friendlyPair(t: Throwable): String = when {
        t is IllegalStateException && t.message?.startsWith("Pairing was rejected") == true -> t.message!!
        t is java.net.ConnectException || t.message?.contains("ECONNREFUSED") == true ->
            "The pairing dialog closed. Open \"Pair device with pairing code\" again and keep it on screen."
        t is java.net.SocketTimeoutException -> "Timed out reaching the pairing dialog. Are both devices on the same Wi-Fi?"
        t is javax.net.ssl.SSLException || t.cause is javax.net.ssl.SSLException ->
            "Wrong code, or the pairing dialog changed. Try again with the code on screen now."
        t is java.io.EOFException || t.message?.contains("EOF") == true ->
            "Wrong code. Check it and try again."
        else -> t.message ?: t.javaClass.simpleName
    }

    /** Connects to adbd; if [port] is null the Wireless-debugging port is discovered via mDNS. */
    suspend fun connect(port: Int? = null): Result<Unit> = lock.withLock {
        withContext(Dispatchers.IO) {
            _state.value = AdbState.Connecting
            runCatching {
                val m = mgr()
                if (m.isConnected) return@runCatching
                val p = port ?: discoverConnectPort()
                    ?: error("Couldn't find Wireless debugging. Turn it on in Developer options (Wi-Fi must be on).")
                val ok = m.connect(host, p)
                check(ok) { "adbd refused the connection" }
                lastPort = p
            }.onSuccess {
                _state.value = AdbState.Connected(host, lastPort)
            }.onFailure {
                Log.w(TAG, "ADB connect failed", it)
                resetManager()
                _state.value = AdbState.Failed(friendly(it))
            }
        }
    }

    private var lastPort = 0

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        resetManager()
        _state.value = AdbState.Disconnected
    }

    private fun resetManager() {
        runCatching { manager?.close() }
        manager = null
    }

    private val isSelf get() = host == "127.0.0.1" || host == "localhost"

    /** Finds the pairing port while the "Pair device with pairing code" dialog is open. */
    suspend fun discoverPairingPort(timeoutMs: Long = 60_000): Int? = discover(AdbMdns.SERVICE_TYPE_TLS_PAIRING, timeoutMs)

    /** Finds the TLS connect port advertised by adbd for [host]. */
    suspend fun discoverConnectPort(timeoutMs: Long = 8_000): Int? = discover(AdbMdns.SERVICE_TYPE_TLS_CONNECT, timeoutMs)

    private suspend fun discover(type: String, timeout: Long): Int? =
        if (isSelf) discoverSelf(type, timeout)
        else AdbDiscovery.find(context, type, host, timeout)?.port

    /**
     * AdbMdns only reports services whose address is one of this device's own addresses (IPv4 or
     * IPv6), which is exactly what we want for ourselves, so no extra filtering here.
     */
    private suspend fun discoverSelf(type: String, timeout: Long): Int? {
        var mdns: AdbMdns? = null
        try {
            return withTimeoutOrNull(timeout) {
                suspendCancellableCoroutine { cont ->
                    mdns = AdbMdns(context, type) { _: InetAddress?, port: Int ->
                        if (port > 0 && cont.isActive) cont.resume(port)
                    }.also { it.start() }
                }
            }
        } finally {
            runCatching { mdns?.stop() }
        }
    }

    /** Runs a shell command and returns its output (stdout + stderr) and exit code. */
    suspend fun shell(command: String, timeoutMs: Long = 30_000): ShellResult = withContext(Dispatchers.IO) {
        ensureConnected()
        val marker = "__KONNECT_EXIT__"
        val bytes = withTimeoutOrNull(timeoutMs) {
            readAll(mgr().openStream(LocalServices.SHELL, "$command 2>&1; echo \"$marker\$?\""))
        } ?: return@withContext ShellResult("Timed out after ${timeoutMs / 1000}s", -1)
        val text = String(bytes)
        val idx = text.lastIndexOf(marker)
        if (idx < 0) ShellResult(text, -1)
        else ShellResult(text.substring(0, idx).trimEnd('\n', '\r'), text.substring(idx + marker.length).trim().toIntOrNull() ?: -1)
    }

    /** Runs a command and returns raw stdout bytes (binary safe, e.g. `screencap -p`). */
    suspend fun exec(command: String, timeoutMs: Long = 15_000): ByteArray = withContext(Dispatchers.IO) {
        ensureConnected()
        withTimeoutOrNull(timeoutMs) { readAll(mgr().openStream("exec:$command")) }
            ?: error("Timed out")
    }

    private suspend fun ensureConnected() {
        if (!isConnected) {
            connect(lastPort.takeIf { it > 0 }).getOrElse {
                if (lastPort > 0) connect().getOrThrow() else throw it
            }
        }
    }

    private fun readAll(stream: AdbStream): ByteArray = stream.use { s ->
        val out = ByteArrayOutputStream()
        s.openInputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = try {
                    input.read(buf)
                } catch (e: java.io.IOException) {
                    if (s.isClosed) -1 else throw e
                }
                if (n < 0) break
                out.write(buf, 0, n)
            }
        }
        out.toByteArray()
    }

    private fun friendly(t: Throwable): String = when {
        t is io.github.muntashirakon.adb.AdbPairingRequiredException ->
            "Not paired yet. Pair with a Wireless debugging code first."
        t.message?.contains("ECONNREFUSED") == true || t is java.net.ConnectException ->
            "Wireless debugging isn't reachable. Make sure it's turned on."
        else -> t.message ?: t.javaClass.simpleName
    }

    companion object {
        fun localAddresses(): Set<String> = AdbDiscovery.localAddresses()

        /** Quotes [s] for a POSIX shell. */
        fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
    }
}
