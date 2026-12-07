package com.konnect.app.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

private const val TAG = "KonnectTransport"
const val KONNECT_PORT = 47788
const val NSD_TYPE = "_konnect._tcp."
val KONNECT_BT_UUID: UUID = UUID.fromString("6b6f6e6e-6563-7400-9a1e-2f3c4d5e6f70")

enum class TransportKind { WIFI, BLUETOOTH }

/** A raw, unencrypted byte pipe to another device. */
class RawLink(
    val input: InputStream,
    val output: OutputStream,
    val closeable: Closeable,
    val kind: TransportKind,
    val host: String? = null,
    val port: Int? = null,
    val bluetoothAddress: String? = null,
)

data class DiscoveredDevice(
    val deviceId: String?,
    val name: String,
    val kind: DeviceKind?,
    val transport: TransportKind,
    val host: String? = null,
    val port: Int? = null,
    val bluetoothAddress: String? = null,
)

// ---------------------------------------------------------------------------------------------
// Wi-Fi (TCP on the local network, discovered with mDNS / Network Service Discovery)
// ---------------------------------------------------------------------------------------------

class WifiTransport(private val context: Context, private val onLink: (RawLink) -> Unit) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private var server: ServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _found = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val found: StateFlow<List<DiscoveredDevice>> = _found.asStateFlow()

    @Volatile var listeningPort: Int = KONNECT_PORT
        private set

    fun start(identity: SelfIdentity) {
        if (server != null) return
        val ss = runCatching { ServerSocket(KONNECT_PORT) }.getOrElse {
            Log.w(TAG, "Port $KONNECT_PORT busy, using a random port", it)
            ServerSocket(0)
        }
        server = ss
        listeningPort = ss.localPort
        thread(name = "konnect-wifi-accept", isDaemon = true) {
            while (!ss.isClosed) {
                val socket = runCatching { ss.accept() }.getOrNull() ?: break
                socket.tcpNoDelay = true
                socket.keepAlive = true
                onLink(
                    RawLink(
                        socket.getInputStream(), socket.getOutputStream(), socket, TransportKind.WIFI,
                        host = socket.inetAddress.hostAddress, port = null,
                    )
                )
            }
        }
        register(identity)
        startDiscovery(identity.deviceId)
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discovery = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        _found.value = emptyList()
    }

    fun connect(host: String, port: Int): RawLink {
        val socket = Socket()
        socket.connect(InetSocketAddress(host, port), 6000)
        socket.tcpNoDelay = true
        socket.keepAlive = true
        return RawLink(socket.getInputStream(), socket.getOutputStream(), socket, TransportKind.WIFI, host, port)
    }

    /** IPv4 addresses of this device, for manual connection. */
    fun localAddresses(): List<String> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val lp: LinkProperties = cm.getLinkProperties(cm.activeNetwork) ?: return emptyList()
        return lp.linkAddresses.mapNotNull { (it.address as? Inet4Address)?.hostAddress }
    }

    private fun register(identity: SelfIdentity) {
        val info = NsdServiceInfo().apply {
            serviceName = identity.name.take(40)
            serviceType = NSD_TYPE
            port = listeningPort
            setAttribute("id", identity.deviceId)
            setAttribute("kind", identity.kind.name)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                Log.w(TAG, "NSD registration failed $code")
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        registration = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    @Volatile private var resolving = false

    private fun startDiscovery(selfId: String) {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        multicastLock = wifi?.createMulticastLock("konnect-mdns")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD discovery failed $errorCode")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                resolveQueue.add(info)
                resolveNext(selfId)
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                _found.value = _found.value.filterNot { it.name == info.serviceName }
            }
        }
        discovery = listener
        runCatching { nsd.discoverServices(NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext(selfId: String) {
        synchronized(this) {
            if (resolving) return
            val next = resolveQueue.poll() ?: return
            resolving = true
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) {
                    synchronized(this@WifiTransport) { resolving = false }
                    resolveNext(selfId)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val id = info.attributes["id"]?.let { String(it) }
                    val host = if (Build.VERSION.SDK_INT >= 34) {
                        info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                            ?: info.hostAddresses.firstOrNull()?.hostAddress
                    } else info.host?.hostAddress
                    if (id != null && id != selfId && host != null) {
                        val kind = info.attributes["kind"]?.let { runCatching { DeviceKind.valueOf(String(it)) }.getOrNull() }
                        val d = DiscoveredDevice(id, info.serviceName, kind, TransportKind.WIFI, host, info.port)
                        _found.value = _found.value.filterNot { it.deviceId == id } + d
                    }
                    synchronized(this@WifiTransport) { resolving = false }
                    resolveNext(selfId)
                }
            })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Bluetooth (RFCOMM). Devices must first be paired in the system Bluetooth settings.
// ---------------------------------------------------------------------------------------------

@SuppressLint("MissingPermission")
class BluetoothTransport(private val context: Context, private val onLink: (RawLink) -> Unit) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var server: BluetoothServerSocket? = null

    val available: Boolean get() = adapter != null

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 || context.applicationInfo.targetSdkVersion < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (server != null || !hasPermission()) return
        val a = adapter ?: return
        if (!a.isEnabled) return
        val ss = runCatching { a.listenUsingRfcommWithServiceRecord("Konnect", KONNECT_BT_UUID) }
            .onFailure { Log.w(TAG, "RFCOMM listen failed", it) }
            .getOrNull() ?: return
        server = ss
        thread(name = "konnect-bt-accept", isDaemon = true) {
            while (server === ss) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                onLink(RawLink(s.inputStream, s.outputStream, s, TransportKind.BLUETOOTH, bluetoothAddress = s.remoteDevice.address))
            }
            if (server === ss) server = null
        }
    }

    fun stop() {
        val s = server
        server = null
        runCatching { s?.close() }
    }

    fun bondedDevices(): List<DiscoveredDevice> {
        if (!hasPermission()) return emptyList()
        val a = adapter ?: return emptyList()
        return runCatching {
            a.bondedDevices.map {
                DiscoveredDevice(null, it.name ?: it.address, null, TransportKind.BLUETOOTH, bluetoothAddress = it.address)
            }
        }.getOrDefault(emptyList())
    }

    fun connect(address: String): RawLink {
        val a = adapter ?: error("No Bluetooth adapter")
        runCatching { a.cancelDiscovery() }
        val socket = a.getRemoteDevice(address).createRfcommSocketToServiceRecord(KONNECT_BT_UUID)
        socket.connect()
        return RawLink(socket.inputStream, socket.outputStream, socket, TransportKind.BLUETOOTH, bluetoothAddress = address)
    }
}
