package com.konnect.app.telephony

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.konnect.app.KonnectApp
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.Sms
import com.konnect.app.device.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Serves this phone's text messages to the other device (needs RemoteFeature.MESSAGES consent). */
class SmsHost(private val context: Context) {
    private val app get() = KonnectApp.instance
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val names = ContactNames(context)
    private val handler = Handler(Looper.getMainLooper())

    // ---- live updates ----
    private val lock = Any()
    private var observer: ContentObserver? = null
    @Volatile private var lastPushedId = -1L
    private var pushJob: Job? = null

    /** Outgoing messages we sent and haven't seen in the provider yet (address, body, sendId). */
    private class Awaiting(val sendId: Long, val address: String, val body: String)
    private val awaiting = ConcurrentHashMap<Long, Awaiting>()

    // ---- send results ----
    private class SendProgress(val parts: Int) {
        val done = AtomicInteger(0)
        @Volatile var failed: String? = null
    }
    private val sends = ConcurrentHashMap<Long, SendProgress>()
    private var sentReceiver: BroadcastReceiver? = null

    fun onConnected() {
        names.clear()
        registerSentReceiver()
        if (app.remoteHost.isAllowed(RemoteFeature.MESSAGES) && Permissions.smsGranted(context)) startObserving()
    }

    fun onDisconnected() {
        stopObserving()
        unregisterSentReceiver()
        sends.clear()
        awaiting.clear()
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    /** SmsThreadsRequest / SmsMessagesRequest / SmsSend from the other device. */
    fun onPacket(p: Packet, peer: String) {
        val job = scope
        when (p) {
            is Packet.SmsThreadsRequest -> job.launch { handleThreads(p, peer) }
            is Packet.SmsMessagesRequest -> job.launch { handleMessages(p, peer) }
            is Packet.SmsSend -> job.launch { handleSend(p, peer) }
            else -> Unit
        }
    }

    /** True when the request may proceed; otherwise the viewer was told why. */
    private fun allowed(peer: String): Boolean {
        if (!app.remoteHost.checkConsent(RemoteFeature.MESSAGES, peer)) return false
        if (!Permissions.smsGranted(context)) {
            app.connection.sendPacket(
                Packet.RemoteState(
                    RemoteFeature.MESSAGES, false,
                    "Allow Messages permission in Konnect on ${app.prefs.deviceName.value} (Settings → Permissions)",
                ),
            )
            return false
        }
        startObserving()
        return true
    }

    // ------------------------------------------------------------------ queries

    private fun handleThreads(p: Packet.SmsThreadsRequest, peer: String) {
        if (!allowed(peer)) return
        val limit = p.limit.coerceIn(1, 500)
        val threads = runCatching {
            SmsMapping.query(context.contentResolver, null, null, "date DESC", MAX_SCAN)?.use {
                SmsMapping.threads(it, limit, names::nameFor)
            }
        }.getOrNull().orEmpty()
        app.connection.sendPacket(Packet.SmsThreads(threads))
    }

    private fun handleMessages(p: Packet.SmsMessagesRequest, peer: String) {
        if (!allowed(peer)) return
        val limit = p.limit.coerceIn(1, 500)
        val messages = runCatching {
            SmsMapping.query(
                context.contentResolver, "thread_id = ?", arrayOf(p.threadId.toString()), "date DESC", limit + 5,
            )?.use { SmsMapping.messages(it, limit, names::nameFor) }
        }.getOrNull().orEmpty()
        app.connection.sendPacket(Packet.SmsMessages(p.threadId, messages))
    }

    // ------------------------------------------------------------------ sending

    @Suppress("DEPRECATION")
    private fun smsManager(): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    private fun handleSend(p: Packet.SmsSend, peer: String) {
        if (!allowed(peer)) {
            app.connection.sendPacket(Packet.SmsSendResult(p.id, false, "Messages access isn't allowed on ${app.prefs.deviceName.value}"))
            return
        }
        val address = p.address.trim()
        if (address.isEmpty() || p.body.isEmpty()) {
            app.connection.sendPacket(Packet.SmsSendResult(p.id, false, "Nothing to send"))
            return
        }
        try {
            val manager = smsManager()
            val parts = manager.divideMessage(p.body)
            val progress = SendProgress(parts.size)
            sends[p.id] = progress
            awaiting[p.id] = Awaiting(p.id, address, p.body)
            registerSentReceiver()
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            for (i in parts.indices) {
                val intent = Intent(ACTION_SENT)
                    .setPackage(context.packageName)
                    .setData(Uri.parse("konnect://sms-sent/${p.id}/$i"))
                    .putExtra(EXTRA_ID, p.id)
                sentIntents += PendingIntent.getBroadcast(
                    context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
            if (parts.size > 1) {
                manager.sendMultipartTextMessage(address, null, parts, sentIntents, null)
            } else {
                manager.sendTextMessage(address, null, p.body, sentIntents[0], null)
            }
        } catch (e: Exception) {
            sends.remove(p.id)
            awaiting.remove(p.id)
            app.connection.sendPacket(Packet.SmsSendResult(p.id, false, e.message ?: "Couldn't send"))
        }
    }

    private fun onSentPart(id: Long, resultCode: Int) {
        val progress = sends[id] ?: return
        if (resultCode != Activity.RESULT_OK && progress.failed == null) progress.failed = describeError(resultCode)
        val finished = progress.done.incrementAndGet() >= progress.parts
        // Report a failure at once; report success once every part went out.
        if (progress.failed != null || finished) {
            sends.remove(id)
            val error = progress.failed
            app.connection.sendPacket(Packet.SmsSendResult(id, error == null, error.orEmpty()))
            if (error != null) awaiting.remove(id) else scope.launch { echoSent(id) }
        }
    }

    /** After a successful send, make sure the other device gets the outgoing message. */
    private suspend fun echoSent(id: Long) {
        val a = awaiting[id] ?: return
        repeat(6) {
            delay(500)
            pushNew()
            if (!awaiting.containsKey(id)) return
        }
        // The provider never showed the message (some phones skip writing for non-default apps).
        val a2 = awaiting.remove(id) ?: return
        val threadId = threadIdFor(a2.address)
        app.connection.sendPacket(
            Packet.SmsReceived(
                Sms(
                    id = SYNTH_ID_BASE + a.sendId, threadId = threadId, address = a2.address, body = a2.body,
                    date = System.currentTimeMillis(), outgoing = true, read = true, name = names.nameFor(a2.address),
                ),
            ),
        )
    }

    private fun threadIdFor(address: String): Long = runCatching {
        // Look for an existing conversation with this number rather than creating one.
        context.contentResolver.query(
            SmsMapping.SMS_URI, arrayOf("thread_id", "address"), null, null, "date DESC LIMIT 500",
        )?.use { c ->
            while (c.moveToNext()) if (sameAddress(c.getString(1) ?: "", address)) return@runCatching c.getLong(0)
            0L
        } ?: 0L
    }.getOrDefault(0L)

    private fun describeError(code: Int) = when (code) {
        SmsManager.RESULT_ERROR_NO_SERVICE -> "No mobile service"
        SmsManager.RESULT_ERROR_RADIO_OFF -> "Airplane mode is on"
        SmsManager.RESULT_ERROR_NULL_PDU -> "Invalid message"
        else -> "The message couldn't be sent"
    }

    private fun registerSentReceiver() {
        synchronized(lock) {
            if (sentReceiver != null) return
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    onSentPart(intent.getLongExtra(EXTRA_ID, -1), resultCode)
                }
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context, r, IntentFilter(ACTION_SENT).apply { addDataScheme("konnect") },
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                sentReceiver = r
            }
        }
    }

    private fun unregisterSentReceiver() {
        synchronized(lock) {
            sentReceiver?.let { runCatching { context.unregisterReceiver(it) } }
            sentReceiver = null
        }
    }

    // ------------------------------------------------------------------ live updates

    private fun startObserving() {
        synchronized(lock) {
            if (observer != null) return
            lastPushedId = runCatching {
                context.contentResolver.query(
                    SmsMapping.SMS_URI, arrayOf("_id"), null, null, "_id DESC LIMIT 1",
                )?.use { if (it.moveToFirst()) it.getLong(0) else 0L }
            }.getOrNull() ?: 0L
            val o = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) = schedulePush()
            }
            val ok = runCatching {
                context.contentResolver.registerContentObserver(SmsMapping.SMS_URI, true, o)
            }.isSuccess
            if (ok) observer = o
        }
    }

    private fun stopObserving() {
        synchronized(lock) {
            observer?.let { runCatching { context.contentResolver.unregisterContentObserver(it) } }
            observer = null
            pushJob?.cancel()
        }
    }

    private fun schedulePush() {
        synchronized(lock) {
            pushJob?.cancel()
            pushJob = scope.launch {
                delay(400) // debounce: one text produces several change notifications
                pushNew()
            }
        }
    }

    /** Pushes messages newer than the last one we sent, if the other side may see them. */
    private fun pushNew() {
        if (observer == null || !app.remoteHost.isAllowed(RemoteFeature.MESSAGES)) return
        if (!app.connection.peerSupports(3) || !Permissions.smsGranted(context)) return
        val fresh = runCatching {
            context.contentResolver.query(
                SmsMapping.SMS_URI, SmsMapping.PROJECTION, "_id > ?", arrayOf(lastPushedId.toString()), "_id ASC LIMIT 20",
            )?.use { c ->
                buildList { while (c.moveToNext()) SmsMapping.sms(c, names::nameFor)?.let(::add) }
            }
        }.getOrNull().orEmpty()
        for (sms in fresh) {
            lastPushedId = maxOf(lastPushedId, sms.id)
            if (sms.outgoing) {
                awaiting.values.firstOrNull { sameAddress(it.address, sms.address) && it.body == sms.body }
                    ?.let { awaiting.remove(it.sendId) }
            }
            app.connection.sendPacket(Packet.SmsReceived(sms))
        }
    }

    private companion object {
        const val ACTION_SENT = "com.konnect.app.SMS_SENT"
        const val EXTRA_ID = "konnect_send_id"
        const val MAX_SCAN = 3000
        const val SYNTH_ID_BASE = Long.MAX_VALUE / 2
    }
}
