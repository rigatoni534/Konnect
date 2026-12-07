package com.konnect.app.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.konnect.app.KonnectApp
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.NotifAction
import com.konnect.app.core.b64
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Reads this device's notifications so they can be shown on the paired device. */
class NotificationMirrorService : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        KonnectApp.instance.connection.onNotificationListenerReady()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        toMirrored(sbn)?.let { KonnectApp.instance.connection.sendLocalNotification(it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        posted.remove(sbn.key)
        KonnectApp.instance.connection.sendLocalNotificationRemoved(sbn.key)
    }

    fun activeMirrorable(): List<MirroredNotification> =
        runCatching { activeNotifications.orEmpty().mapNotNull(::toMirrored) }.getOrDefault(emptyList())

    private fun toMirrored(sbn: StatusBarNotification): MirroredNotification? {
        if (sbn.packageName == packageName) return null
        val n = sbn.notification
        val flags = n.flags
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) return null
        if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return null
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (flags and Notification.FLAG_LOCAL_ONLY != 0) return null
        if (n.category in setOf(Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_TRANSPORT)) return null
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        val pm = packageManager
        val appName = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        posted[sbn.key] = sbn
        return MirroredNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title.take(200),
            text = text.take(2000),
            time = sbn.postTime,
            iconPng = iconFor(sbn.packageName),
            actions = exportedActions(n),
        )
    }

    private fun exportedActions(n: Notification): List<NotifAction> {
        val actions = n.actions ?: return emptyList()
        return NotifActionExport.select(
            actions.mapIndexed { i, a ->
                RawAction(
                    index = i,
                    title = a.title?.toString(),
                    hasIntent = a.actionIntent != null,
                    semantic = a.semanticAction,
                    freeForm = a.remoteInputs.orEmpty().any { it.allowFreeFormInput },
                )
            }
        )
    }

    /** Fires action [index] of [key]'s notification; fills the free-form RemoteInputs with [reply]. */
    private fun run(key: String, index: Int, reply: String?) {
        val sbn = posted[key] ?: run { Log.w(TAG, "performAction: unknown notification"); return }
        val action = sbn.notification.actions?.getOrNull(index) ?: run { Log.w(TAG, "performAction: bad index"); return }
        val pi = action.actionIntent ?: return
        val fill = Intent()
        val inputs = action.remoteInputs.orEmpty().filter { it.allowFreeFormInput }
        if (reply != null && inputs.isNotEmpty()) {
            val results = Bundle()
            inputs.forEach { results.putCharSequence(it.resultKey, reply) }
            RemoteInput.addResultsToIntent(inputs.toTypedArray(), fill, results)
            RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
        }
        try {
            val options = if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else null
            pi.send(this, 0, fill, null, null, null, options)
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "performAction: intent was cancelled")
        } catch (e: RuntimeException) {
            Log.w(TAG, "performAction failed", e)
        }
    }

    private fun iconFor(pkg: String): String? = iconCache.getOrPut(pkg) {
        runCatching {
            val d = packageManager.getApplicationIcon(pkg)
            val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 96, 96)
            d.draw(Canvas(bmp))
            ByteArrayOutputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                it.toByteArray().b64()
            }
        }.getOrDefault("")
    }.ifEmpty { null }

    companion object {
        @Volatile var instance: NotificationMirrorService? = null
            private set
        private val iconCache = ConcurrentHashMap<String, String>()
        private const val TAG = "NotifMirror"

        /** Notifications we've mirrored, by key, so their actions can be run later. */
        private val posted = ConcurrentHashMap<String, StatusBarNotification>()

        val isConnected: Boolean get() = instance != null

        fun isEnabled(context: Context) =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun requestInterruptionFilter(filter: Int): Boolean =
            instance?.runCatching { requestInterruptionFilter(filter) }?.isSuccess == true

        fun dismiss(key: String) {
            instance?.runCatching { cancelNotification(key) }
        }

        /**
         * Runs action [index] (as listed in MirroredNotification.actions) of this device's
         * notification [key], filling its RemoteInput with [reply] for Reply actions.
         * Failures (notification gone, no access, cancelled intent) are logged only.
         */
        fun performAction(key: String, index: Int, reply: String?) {
            instance?.runCatching { run(key, index, reply) }
        }
    }
}

/** One action of a notification as the exporter sees it (kept free of framework types for tests). */
internal data class RawAction(
    val index: Int,
    val title: String?,
    val hasIntent: Boolean,
    val semantic: Int,
    /** Has a RemoteInput that accepts typed text. */
    val freeForm: Boolean,
)

/** Decides which of a notification's actions are worth offering on the other device. */
internal object NotifActionExport {
    const val MAX = 3
    private const val SEMANTIC_CALL = 10

    /** Reply actions first (they're the point), then the rest in order; at most [MAX]. */
    fun select(raw: List<RawAction>): List<NotifAction> =
        raw.filter { it.hasIntent && !it.title.isNullOrBlank() && it.semantic != SEMANTIC_CALL }
            .sortedBy { if (it.freeForm) 0 else 1 }
            .take(MAX)
            .map { NotifAction(it.index, it.title!!.trim().take(40), it.freeForm) }
}
