package com.konnect.app.gallery

import android.content.Context
import com.konnect.app.KonnectApp
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.Packet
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
import java.util.concurrent.ConcurrentHashMap

/** Browses the other device's photos. */
class GalleryViewer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app get() = KonnectApp.instance

    private val _items = MutableStateFlow<List<GalleryItem>>(emptyList())
    val items: StateFlow<List<GalleryItem>> = _items.asStateFlow()

    private val _total = MutableStateFlow(0)
    val total: StateFlow<Int> = _total.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** Ids of photos already saved on this device during this session. */
    private val _downloaded = MutableStateFlow<Set<Long>>(emptySet())
    val downloaded: StateFlow<Set<Long>> = _downloaded.asStateFlow()

    private val requested: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private var timeout: Job? = null

    /** Reloads from the newest photo. */
    fun refresh() {
        _items.value = emptyList()
        _total.value = 0
        request(0)
    }

    /** Asks for the next page unless one is already on its way or everything is loaded. */
    fun loadMore() {
        if (_loading.value) return
        val have = _items.value.size
        if (have == 0 || have >= _total.value) return
        request(have)
    }

    private fun request(offset: Int) {
        _loading.value = true
        timeout?.cancel()
        // If the phone never answers (e.g. waiting for consent), let the user try again.
        timeout = scope.launch {
            delay(REQUEST_TIMEOUT_MS)
            _loading.value = false
        }
        app.connection.sendPacket(Packet.GalleryRequest(offset, PAGE_SIZE))
    }

    /** Asks for full-size copies; they arrive as file transfers and are saved to Pictures/Konnect. */
    fun download(ids: Collection<Long>) {
        val list = ids.distinct()
        if (list.isEmpty()) return
        requested += list
        app.connection.sendPacket(Packet.GalleryFetch(list))
        app.connection.postMessage(
            if (list.size == 1) "Downloading 1 photo to Pictures/Konnect" else "Downloading ${list.size} photos to Pictures/Konnect",
        )
    }

    /** True if this device asked for photo [id] (so TransferManager accepts it as a gallery download). */
    fun wasRequested(id: Long) = id in requested

    /** TransferManager: photo [id] finished saving. */
    fun markDownloaded(id: Long) {
        requested -= id
        _downloaded.update { it + id }
    }

    /** GalleryPage from the other device. */
    fun onPacket(p: Packet, peer: String) {
        if (p !is Packet.GalleryPage) return
        timeout?.cancel()
        _total.value = p.total
        _items.update { cur ->
            when {
                p.offset == 0 -> p.items
                p.offset == cur.size -> cur + p.items.filter { n -> cur.none { it.id == n.id } }
                else -> cur // stale page
            }
        }
        // An empty follow-up page means the phone has nothing more; stop asking.
        if (p.items.isEmpty() && p.offset > 0) _total.value = _items.value.size
        _loading.value = false
    }

    fun onDisconnected() {
        timeout?.cancel()
        _loading.value = false
        _items.value = emptyList()
        _total.value = 0
        requested.clear()
    }

    private companion object {
        const val PAGE_SIZE = 60
        const val REQUEST_TIMEOUT_MS = 20_000L
    }
}
