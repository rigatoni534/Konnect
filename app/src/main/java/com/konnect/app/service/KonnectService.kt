package com.konnect.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.core.TransportKind
import com.konnect.app.ui.widget.KonnectWidget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Foreground service that keeps the Wi-Fi/Bluetooth link alive while Konnect isn't on screen. */
class KonnectService : LifecycleService() {

    override fun onCreate() {
        super.onCreate()
        val app = KonnectApp.instance
        startInForeground("Konnect", "Waiting for your other device…")
        app.connection.start()
        app.adb.autoConnect()
        // Keep the home-screen widget in sync (at most every 3 seconds).
        lifecycleScope.launch {
            widgetRefresh.collect {
                KonnectWidget.refresh(this@KonnectService)
                delay(3_000)
            }
        }
        // Widgets can show this device too.
        lifecycleScope.launch { app.monitor.status.collect { widgetRefresh.tryEmit(Unit) } }
        lifecycleScope.launch {
            combine(app.connection.state, app.connection.remoteStatus) { s, st -> s to st }.collect { (s, st) ->
                val (title, text) = when (s) {
                    is LinkState.Connected -> {
                        val via = if (s.transport == TransportKind.WIFI) "Wi-Fi" else "Bluetooth"
                        val battery = st?.takeIf { it.batteryPercent >= 0 }?.let {
                            " · ${it.batteryPercent}%" + if (it.charging) " charging" else ""
                        }.orEmpty()
                        "Connected to ${s.name}" to "via $via$battery"
                    }
                    is LinkState.Pairing -> "Pairing with ${s.peerName}" to "Code ${s.code}"
                    is LinkState.Connecting -> "Connecting…" to s.target
                    LinkState.Idle -> "Konnect" to
                        if (app.prefs.paired.value.isEmpty()) "Ready to pair" else "Looking for your devices…"
                }
                Notifications.notify(
                    this@KonnectService, Notifications.ID_SERVICE,
                    Notifications.serviceNotification(
                        this@KonnectService, title, text,
                        battery = st?.batteryPercent, charging = st?.charging == true,
                        connected = s is LinkState.Connected,
                    ),
                )
                widgetRefresh.tryEmit(Unit)
            }
        }
    }

    private val widgetRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private fun startInForeground(title: String, text: String) {
        val n = Notifications.serviceNotification(this, title, text)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, Notifications.ID_SERVICE, n, type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        KonnectApp.instance.connection.stop()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "com.konnect.app.STOP"

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, KonnectService::class.java)) }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, KonnectService::class.java).setAction(ACTION_STOP))
        }
    }
}
