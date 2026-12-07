package com.konnect.app.service

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.konnect.app.KonnectApp
import com.konnect.app.core.MirroredNotification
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
        return MirroredNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title.take(200),
            text = text.take(2000),
            time = sbn.postTime,
            iconPng = iconFor(sbn.packageName),
        )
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
         * notification [key], filling its RemoteInput with [reply] for Reply actions. STUB.
         */
        fun performAction(key: String, index: Int, reply: String?) = Unit
    }
}
