package com.konnect.app.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** A Wireless-debugging service seen on the network. */
data class AdbService(val host: String, val port: Int)

/**
 * mDNS lookup of Wireless-debugging services on *other* devices. libadb's AdbMdns only reports
 * services whose address belongs to this device, so it can't find the other device's ports.
 */
object AdbDiscovery {
    private const val TAG = "KonnectAdbMdns"

    /**
     * Finds a service of [type] ([AdbMdns.SERVICE_TYPE_TLS_PAIRING] / [AdbMdns.SERVICE_TYPE_TLS_CONNECT]).
     * With [host] set, only that device is accepted; otherwise the first device that isn't this one.
     */
    suspend fun find(context: Context, type: String, host: String?, timeoutMs: Long): AdbService? {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        val wanted = host?.takeIf { it.isNotBlank() }?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
        val mine = localAddresses()
        var listener: NsdManager.DiscoveryListener? = null
        try {
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    val queue = ConcurrentLinkedQueue<NsdServiceInfo>()
                    val resolving = AtomicBoolean(false)

                    fun accept(addresses: List<InetAddress>, port: Int): AdbService? {
                        if (port <= 0) return null
                        val match = if (wanted != null) addresses.firstOrNull { it == wanted || it.hostAddress == host }
                        else addresses.filterNot { it.isLoopbackAddress || it.hostAddress?.substringBefore('%') in mine }
                            .let { list -> list.firstOrNull { it is Inet4Address } ?: list.firstOrNull() }
                        return match?.let { AdbService(host?.takeIf { h -> h.isNotBlank() } ?: it.hostAddress!!.substringBefore('%'), port) }
                    }

                    // Older NsdManager versions resolve one service at a time.
                    fun next() {
                        if (!cont.isActive || !resolving.compareAndSet(false, true)) return
                        val info = queue.poll() ?: run { resolving.set(false); return }
                        @Suppress("DEPRECATION")
                        nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {
                                resolving.set(false); next()
                            }

                            override fun onServiceResolved(si: NsdServiceInfo) {
                                resolving.set(false)
                                val addresses = if (Build.VERSION.SDK_INT >= 34) si.hostAddresses
                                else @Suppress("DEPRECATION") listOfNotNull(si.host)
                                val found = accept(addresses, si.port)
                                if (found != null && cont.isActive) cont.resume(found) else next()
                            }
                        })
                    }

                    val l = object : NsdManager.DiscoveryListener {
                        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                            Log.w(TAG, "Discovery failed: $errorCode")
                        }
                        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                        override fun onDiscoveryStarted(serviceType: String) = Unit
                        override fun onDiscoveryStopped(serviceType: String) = Unit
                        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                            queue.add(serviceInfo); next()
                        }
                    }
                    listener = l
                    nsd.discoverServices("_$type._tcp", NsdManager.PROTOCOL_DNS_SD, l)
                }
            }
        } finally {
            listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        }
    }

    /** Every address of this device, IPv4 and IPv6, without the %scope suffix. */
    fun localAddresses(): Set<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .mapNotNull { it.hostAddress?.substringBefore('%') }
            .toSet()
    }.getOrDefault(emptySet())
}
