package com.konnect.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.konnect.app.adb.AdbManager
import com.konnect.app.core.ConnectionManager
import com.konnect.app.remote.RemoteHost
import com.konnect.app.remote.RemoteViewer
import com.konnect.app.update.Updater
import com.konnect.app.gallery.GalleryHost
import com.konnect.app.gallery.GalleryViewer
import com.konnect.app.media.NowPlayingHost
import com.konnect.app.media.NowPlayingViewer
import com.konnect.app.telephony.CallWatcher
import com.konnect.app.telephony.SmsHost
import com.konnect.app.telephony.SmsViewer
import com.konnect.app.transfer.TransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.konnect.app.core.Prefs
import com.konnect.app.device.Controls
import com.konnect.app.device.DeviceMonitor
import com.konnect.app.service.Notifications

class KonnectApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var monitor: DeviceMonitor
        private set
    lateinit var controls: Controls
        private set
    lateinit var connection: ConnectionManager
        private set
    lateinit var adb: AdbManager
        private set
    lateinit var remoteHost: RemoteHost
        private set
    lateinit var remoteViewer: RemoteViewer
        private set
    lateinit var updater: Updater
        private set

    // Konnect 3.1 features. Each handles its own packets; ConnectionManager routes to them.
    lateinit var transfers: TransferManager
        private set
    lateinit var galleryHost: GalleryHost
        private set
    lateinit var galleryViewer: GalleryViewer
        private set
    lateinit var smsHost: SmsHost
        private set
    lateinit var smsViewer: SmsViewer
        private set
    lateinit var calls: CallWatcher
        private set
    lateinit var nowPlayingHost: NowPlayingHost
        private set
    lateinit var nowPlaying: NowPlayingViewer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var startedActivities = 0
    val isInForeground: Boolean get() = startedActivities > 0

    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifications.createChannels(this)
        prefs = Prefs(this)
        adb = AdbManager(this, prefs)
        remoteHost = RemoteHost(this)
        remoteViewer = RemoteViewer(this)
        updater = Updater(this, prefs)
        transfers = TransferManager(this)
        galleryHost = GalleryHost(this)
        galleryViewer = GalleryViewer(this)
        smsHost = SmsHost(this)
        smsViewer = SmsViewer(this)
        calls = CallWatcher(this)
        nowPlayingHost = NowPlayingHost(this)
        nowPlaying = NowPlayingViewer(this)
        monitor = DeviceMonitor(this, prefs)
        controls = Controls(this, monitor)
        connection = ConnectionManager(this, prefs, monitor, controls)
        // Show ADB connection changes in our status (and so on the other device's controls).
        appScope.launch { adb.self.state.collect { monitor.refresh() } }
        Updater.schedule(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { startedActivities++ }
            override fun onActivityStopped(a: Activity) { startedActivities-- }
            override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    companion object {
        lateinit var instance: KonnectApp
            private set
    }
}
