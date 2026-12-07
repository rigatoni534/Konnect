package com.konnect.app.transfer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.core.LinkState
import com.konnect.app.core.Packet
import com.konnect.app.core.TransportKind
import com.konnect.app.core.b64
import com.konnect.app.core.unb64
import com.konnect.app.service.Notifications
import com.konnect.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

enum class TransferDirection { IN, OUT }
enum class TransferState { ACTIVE, DONE, FAILED, CANCELLED }

/** One file moving to or from the other device, as shown in the UI. */
data class Transfer(
    val id: Long,
    val name: String,
    val size: Long,
    val bytesDone: Long,
    val direction: TransferDirection,
    val state: TransferState,
    /** Where a received file was saved (null until it's complete, and for sent files). */
    val uri: Uri? = null,
    val peer: String,
    val mime: String = "application/octet-stream",
    val error: String? = null,
) {
    val progress: Float get() = if (size <= 0) 0f else (bytesDone.toFloat() / size).coerceIn(0f, 1f)
}

/** "3.4 MB" style sizes. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (v >= 100 || i == 0 && v >= 10) "%.0f %s".format(v, units[i]) else "%.1f %s".format(v, units[i])
}

/**
 * File transfers in both directions (Konnect 3.1). Receives FileStart/FileChunk/FileEnd/
 * FileCancel from ConnectionManager; [send] streams files to the other device.
 */
class TransferManager(private val context: Context) {
    private val app get() = KonnectApp.instance
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _transfers = MutableStateFlow<List<Transfer>>(emptyList())
    /** Newest first: everything in progress plus the last few finished. */
    val transfers: StateFlow<List<Transfer>> = _transfers.asStateFlow()

    private open class Track(val id: Long, val peer: String) {
        @Volatile var lastUi = 0L
        @Volatile var lastNotif = 0L
    }

    private class Incoming(
        id: Long, peer: String, val name: String, val size: Long, val galleryId: Long?,
        val target: FileTarget, val assembler: FileChunks.Assembler,
    ) : Track(id, peer) {
        var closed = false
    }

    private class Outgoing(id: Long, peer: String) : Track(id, peer) {
        @Volatile var cancelled = false
        @Volatile var remoteReason: String? = null
    }

    private class Source(val name: String, val size: Long, val mime: String, val stream: InputStream, val galleryId: Long?)

    private val incoming = ConcurrentHashMap<Long, Incoming>()
    private val outgoing = ConcurrentHashMap<Long, Outgoing>()

    // ------------------------------------------------------------------ sending

    /** Sends [uris] to the other device, one after another. */
    fun send(uris: List<Uri>) = enqueue(uris.map { it to null })

    /** Sends the full-size photos with these MediaStore image ids, tagged as gallery downloads. */
    fun sendGalleryImages(ids: List<Long>) =
        enqueue(ids.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it) to it })

    private fun enqueue(items: List<Pair<Uri, Long?>>) {
        val conn = app.connection
        val peer = (conn.state.value as? LinkState.Connected)?.name
        if (peer == null) {
            conn.postMessage("Not connected")
            return
        }
        if (!conn.peerSupports(3)) {
            conn.postMessage("Update Konnect on $peer to send files")
            return
        }
        // Open every file right away: a share's read permission can end once the sharing screen closes.
        val sources = items.mapNotNull { (uri, gallery) ->
            open(uri, gallery) ?: run {
                conn.postMessage("Couldn't read ${uri.lastPathSegment ?: "that file"}")
                null
            }
        }
        if (sources.isEmpty()) return
        val total = sources.sumOf { it.size.coerceAtLeast(0) }
        if (conn.transport == TransportKind.BLUETOOTH && total > BT_WARN_BYTES) {
            conn.postMessage("Sending ${formatBytes(total)} over Bluetooth will be slow. Use Wi-Fi for big files.")
        }
        val queued = sources.map { src ->
            val o = Outgoing(newId(), peer)
            outgoing[o.id] = o
            addRow(Transfer(o.id, src.name, src.size.coerceAtLeast(0), 0, TransferDirection.OUT, TransferState.ACTIVE, peer = peer, mime = src.mime))
            showProgress(o.id)
            src to o
        }
        scope.launch {
            for ((src, o) in queued) sendOne(src, o)
        }
    }

    private fun newId() = Random.nextLong(1, 1L shl 52)

    private fun open(uri: Uri, galleryId: Long?): Source? {
        val cr = context.contentResolver
        var name: String? = null
        var size = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        val stream = try {
            cr.openInputStream(uri)
        } catch (_: Exception) {
            null
        } ?: return null
        if (size < 0) {
            size = try {
                cr.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            } catch (_: Exception) {
                -1L
            }
        }
        val fileName = FileChunks.sanitizeName(name ?: uri.lastPathSegment ?: "file")
        val mime = cr.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        return Source(fileName, size, mime, stream, galleryId)
    }

    private suspend fun sendOne(src: Source, o: Outgoing) {
        val conn = app.connection
        val id = o.id
        var spool: File? = null
        try {
            if (o.cancelled) {
                finish(id, TransferState.CANCELLED)
                return
            }
            var input = src.stream
            var size = src.size
            if (size < 0) { // unknown length: spool to cache so the receiver knows the size up front
                val f = File.createTempFile("send", ".tmp", context.cacheDir)
                spool = f
                src.stream.use { s -> f.outputStream().use { s.copyTo(it) } }
                size = f.length()
                input = f.inputStream()
                _transfers.update { l -> l.map { if (it.id == id) it.copy(size = size) else it } }
            }
            if (!conn.sendAwait(Packet.FileStart(id, src.name, size, src.mime, src.galleryId))) {
                finish(id, TransferState.FAILED, "Connection lost")
                return
            }
            var done = 0L
            var lost = false
            val result = FileChunks.stream(input) { seq, data ->
                if (o.cancelled) return@stream false
                if (!conn.sendAwait(Packet.FileChunk(id, seq, data.b64()))) {
                    lost = true
                    return@stream false
                }
                done += data.size
                progress(o, done, size)
                true
            }
            when {
                result == null && lost -> finish(id, TransferState.FAILED, "Connection lost")
                result == null -> endCancelled(o)
                o.cancelled -> endCancelled(o)
                result.bytes != size -> {
                    conn.sendPacket(Packet.FileCancel(id, "The file changed while it was being sent"))
                    finish(id, TransferState.FAILED, "The file changed while sending")
                }
                !conn.sendAwait(Packet.FileEnd(id, result.sha256)) -> finish(id, TransferState.FAILED, "Connection lost")
                else -> finish(id, TransferState.DONE)
            }
        } catch (e: Exception) {
            conn.sendPacket(Packet.FileCancel(id, "Couldn't read the file"))
            finish(id, TransferState.FAILED, "Couldn't read the file")
        } finally {
            runCatching { src.stream.close() }
            spool?.delete()
            outgoing.remove(id)
        }
    }

    private fun endCancelled(o: Outgoing) {
        val reason = o.remoteReason
        if (reason != null) finish(o.id, TransferState.FAILED, reason.ifBlank { "${o.peer} cancelled" })
        else finish(o.id, TransferState.CANCELLED)
    }

    // ------------------------------------------------------------------ cancel

    /** Cancels a transfer in either direction and tells the other device. */
    fun cancel(id: Long) {
        val o = outgoing[id]
        if (o != null) {
            o.cancelled = true
            app.connection.sendPacket(Packet.FileCancel(id, "Cancelled"))
            finish(id, TransferState.CANCELLED)
            return
        }
        val i = incoming[id] ?: return
        abort(i)
        app.connection.sendPacket(Packet.FileCancel(id, "Cancelled"))
        finish(id, TransferState.CANCELLED)
    }

    // ------------------------------------------------------------------ receiving

    /** Called on the link's read thread for every file_* packet. [peer] is the other device's name. */
    fun onPacket(p: Packet, peer: String) {
        when (p) {
            is Packet.FileStart -> onStart(p, peer)
            is Packet.FileChunk -> onChunk(p)
            is Packet.FileEnd -> onEnd(p)
            is Packet.FileCancel -> onCancel(p)
            else -> Unit
        }
    }

    private fun onStart(p: Packet.FileStart, peer: String) {
        val conn = app.connection
        if (incoming.containsKey(p.id)) return
        val requestedPhoto = p.galleryId != null && app.galleryViewer.wasRequested(p.galleryId)
        if (!requestedPhoto && !app.prefs.settings.value.receiveFiles) {
            conn.sendPacket(Packet.FileCancel(p.id, "${app.prefs.deviceName.value} turned off receiving files"))
            return
        }
        if (p.size < 0) {
            conn.sendPacket(Packet.FileCancel(p.id, "Invalid file size"))
            return
        }
        val target = try {
            FileStore.create(context, p.name, p.mime, requestedPhoto)
        } catch (e: Exception) {
            conn.sendPacket(Packet.FileCancel(p.id, "${app.prefs.deviceName.value} couldn't save the file"))
            conn.postMessage("Couldn't save ${p.name}: ${e.message}")
            return
        }
        val inc = Incoming(
            p.id, peer, target.name, p.size, if (requestedPhoto) p.galleryId else null,
            target, FileChunks.Assembler(target.out, p.size),
        )
        incoming[p.id] = inc
        addRow(Transfer(p.id, target.name, p.size, 0, TransferDirection.IN, TransferState.ACTIVE, peer = peer, mime = p.mime))
        showProgress(p.id)
    }

    private fun onChunk(p: Packet.FileChunk) {
        val inc = incoming[p.id] ?: return
        try {
            val data = p.data.unb64()
            synchronized(inc) {
                if (inc.closed) return
                inc.assembler.accept(p.seq, data)
            }
        } catch (e: Exception) {
            fail(inc, "Couldn't save ${inc.name}: ${e.message}", "${app.prefs.deviceName.value} couldn't save the file")
            return
        }
        progress(inc, inc.assembler.received, inc.size)
    }

    private fun onEnd(p: Packet.FileEnd) {
        val inc = incoming[p.id] ?: return
        val verdict: FileChunks.Verdict
        val uri: android.net.Uri?
        synchronized(inc) {
            if (inc.closed) return
            inc.closed = true
            incoming.remove(inc.id)
            runCatching { inc.target.out.close() }
            verdict = inc.assembler.verify(p.sha256)
            uri = if (verdict == FileChunks.Verdict.OK) {
                try {
                    inc.target.commit()
                } catch (e: Exception) {
                    inc.target.discard()
                    null
                }
            } else {
                inc.target.discard()
                null
            }
        }
        when {
            verdict == FileChunks.Verdict.OK && uri != null -> {
                finish(inc.id, TransferState.DONE, uri = uri)
                inc.galleryId?.let { app.galleryViewer.markDownloaded(it) }
            }
            verdict == FileChunks.Verdict.OK -> finish(inc.id, TransferState.FAILED, "Couldn't save the file")
            verdict == FileChunks.Verdict.SIZE_MISMATCH -> finish(inc.id, TransferState.FAILED, "The file arrived incomplete")
            else -> finish(inc.id, TransferState.FAILED, "The file was corrupted in transit")
        }
    }

    private fun onCancel(p: Packet.FileCancel) {
        val o = outgoing[p.id]
        if (o != null) {
            o.remoteReason = p.reason
            o.cancelled = true
            if (p.reason.isNotBlank()) app.connection.postMessage(p.reason)
            return
        }
        val inc = incoming[p.id] ?: return
        abort(inc)
        finish(inc.id, TransferState.CANCELLED)
    }

    /** The link dropped: fail/clean up every transfer in progress. */
    fun onDisconnected() {
        incoming.values.toList().forEach { abort(it); finish(it.id, TransferState.FAILED, "Connection lost") }
        outgoing.values.toList().forEach { it.cancelled = true; finish(it.id, TransferState.FAILED, "Connection lost") }
    }

    private fun abort(inc: Incoming) {
        synchronized(inc) {
            if (inc.closed) return
            inc.closed = true
            incoming.remove(inc.id)
            runCatching { inc.target.out.close() }
            inc.target.discard()
        }
    }

    private fun fail(inc: Incoming, message: String, tellPeer: String) {
        abort(inc)
        app.connection.sendPacket(Packet.FileCancel(inc.id, tellPeer))
        finish(inc.id, TransferState.FAILED, message)
    }

    // ------------------------------------------------------------------ state + notifications

    private fun addRow(t: Transfer) = _transfers.update { listOf(t) + it }

    private fun progress(t: Track, done: Long, size: Long) {
        val now = System.currentTimeMillis()
        if (now - t.lastUi >= 100) {
            t.lastUi = now
            _transfers.update { l -> l.map { if (it.id == t.id && it.state == TransferState.ACTIVE) it.copy(bytesDone = done) else it } }
        }
        if (now - t.lastNotif >= 600) {
            t.lastNotif = now
            showProgress(t.id)
        }
    }

    /** Moves an active transfer to [state] (no-op if it already finished) and posts the notification. */
    private fun finish(id: Long, state: TransferState, error: String? = null, uri: Uri? = null) {
        var done: Transfer? = null
        _transfers.update { list ->
            done = null
            list.map {
                if (it.id == id && it.state == TransferState.ACTIVE) {
                    it.copy(
                        state = state, error = error, uri = uri,
                        bytesDone = if (state == TransferState.DONE) it.size else it.bytesDone,
                    ).also { r -> done = r }
                } else it
            }
        }
        val t = done ?: return
        _transfers.update { list ->
            var kept = 0
            list.filter { it.state == TransferState.ACTIVE || ++kept <= KEEP_FINISHED }
        }
        notifyFinished(t)
    }

    private fun notificationId(id: Long) = NOTIF_BASE + (id % 90_000).toInt()

    private fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_PROGRESS, "File transfers in progress", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Finished file transfers", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun showProgress(id: Long) {
        val t = _transfers.value.firstOrNull { it.id == id } ?: return
        if (t.state != TransferState.ACTIVE) return
        ensureChannels()
        val out = t.direction == TransferDirection.OUT
        val cancel = PendingIntent.getBroadcast(
            context, notificationId(id),
            Intent(context, TransferActionReceiver::class.java).setAction(TransferActionReceiver.ACTION_CANCEL)
                .putExtra(TransferActionReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setColor(0xFF4F3FCC.toInt())
            .setContentTitle(if (out) "Sending ${t.name}" else "Receiving ${t.name}")
            .setContentText("${if (out) "to" else "from"} ${t.peer} · ${formatBytes(t.bytesDone)} of ${formatBytes(t.size)}")
            .setProgress(100, (t.progress * 100).toInt(), t.size <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp())
            .addAction(0, "Cancel", cancel)
            .build()
        Notifications.notify(context, notificationId(id), n)
    }

    private fun notifyFinished(t: Transfer) {
        val nid = notificationId(t.id)
        if (t.state == TransferState.CANCELLED) {
            Notifications.cancel(context, nid)
            return
        }
        ensureChannels()
        val out = t.direction == TransferDirection.OUT
        val b = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setColor(0xFF4F3FCC.toInt())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, false)
            .setOngoing(false)
        when (t.state) {
            TransferState.DONE -> {
                b.setContentTitle(if (out) "Sent ${t.name} to ${t.peer}" else "Received ${t.name} from ${t.peer}")
                    .setContentText(formatBytes(t.size))
                val open = openIntent(t)
                b.setContentIntent(
                    if (open != null) PendingIntent.getActivity(context, nid, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    else openApp()
                )
                if (out) b.setTimeoutAfter(15_000)
            }
            else -> b.setContentTitle(if (out) "Couldn't send ${t.name}" else "Couldn't receive ${t.name}")
                .setContentText(t.error ?: "The transfer failed")
                .setContentIntent(openApp())
        }
        Notifications.notify(context, nid, b.build())
    }

    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CHANNEL_PROGRESS = "transfers"
        const val CHANNEL_DONE = "transfers_done"
        private const val NOTIF_BASE = 6000
        private const val KEEP_FINISHED = 10
        private const val BT_WARN_BYTES = 25L * 1024 * 1024

        /** An intent that opens a received file in whatever app handles it, or null if it isn't saved. */
        fun openIntent(t: Transfer): Intent? {
            val uri = t.uri ?: return null
            if (t.direction != TransferDirection.IN || t.state != TransferState.DONE) return null
            return Intent(Intent.ACTION_VIEW).setDataAndType(uri, t.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
