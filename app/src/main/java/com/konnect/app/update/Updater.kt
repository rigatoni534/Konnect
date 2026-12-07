package com.konnect.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.konnect.app.BuildConfig
import com.konnect.app.KonnectApp
import com.konnect.app.core.KonnectJson
import com.konnect.app.core.Prefs
import com.konnect.app.service.Alerts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

private const val TAG = "KonnectUpdater"

/** Checks GitHub Releases for a newer Konnect APK and installs it. */
class Updater(private val context: Context, private val prefs: Prefs) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class Downloading(val progress: Float) : State
        data class UpToDate(val checkedAt: Long) : State
        data class Available(val version: String, val notes: String, val file: String) : State
        data object Installing : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val lock = Mutex()

    private val assetName = if (BuildConfig.FLAVOR == "direct") "Konnect-direct.apk" else "Konnect-standard.apk"
    private val dir get() = File(context.cacheDir, "updates").apply { mkdirs() }

    suspend fun check(userInitiated: Boolean): State = lock.withLock {
        withContext(Dispatchers.IO) {
            _state.value = State.Checking
            val result = runCatching { doCheck(userInitiated) }.getOrElse {
                Log.w(TAG, "Update check failed", it)
                State.Failed(if (it is java.net.UnknownHostException) "No internet connection" else it.message ?: "Update check failed")
            }
            prefs.lastUpdateCheck = System.currentTimeMillis()
            _state.value = result
            result
        }
    }

    /** Called when the app opens; checks at most every 6 hours. */
    suspend fun checkIfDue() {
        if (!prefs.settings.value.autoUpdateCheck) return
        if (System.currentTimeMillis() - prefs.lastUpdateCheck < TimeUnit.HOURS.toMillis(6)) return
        check(userInitiated = false)
    }

    private fun doCheck(userInitiated: Boolean): State {
        val releases = KonnectJson.parseToJsonElement(get("https://api.github.com/repos/$REPO/releases?per_page=10")) as JsonArray
        val includePre = prefs.settings.value.includePrereleases
        var release: JsonObject? = null
        var asset: JsonObject? = null
        for (r in releases.map { it.jsonObject }) {
            if (r["draft"]?.jsonPrimitive?.boolean == true) continue
            if (!includePre && r["prerelease"]?.jsonPrimitive?.boolean == true) continue
            val a = r["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { it.str("name") == assetName }
                ?: continue
            release = r
            asset = a
            break
        }
        if (release == null || asset == null) return State.UpToDate(System.currentTimeMillis())

        val assetId = asset["id"]!!.jsonPrimitive.long
        val file = File(dir, "konnect-$assetId.apk")
        if (assetId == prefs.lastSeenUpdateAsset && !file.exists()) {
            // Already inspected this exact file and it wasn't newer.
            return State.UpToDate(System.currentTimeMillis())
        }
        if (!file.exists()) {
            dir.listFiles()?.forEach { it.delete() }
            download(asset.str("browser_download_url"), file)
        }
        prefs.lastSeenUpdateAsset = assetId

        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: run { file.delete(); return State.Failed("The downloaded file isn't a valid APK") }
        if (info.packageName != context.packageName) {
            file.delete()
            return State.Failed("The release APK is for a different build (${info.packageName})")
        }
        val current = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        return if (info.longVersionCode > current) {
            val version = info.versionName ?: release.str("tag_name")
            if (!userInitiated) Alerts.updateAvailable(context, version)
            State.Available(version, release.str("body"), file.path)
        } else {
            file.delete()
            State.UpToDate(System.currentTimeMillis())
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Konnect-Updater")
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) error("GitHub answered ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String, target: File) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "Konnect-Updater")
        c.instanceFollowRedirects = true
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        try {
            if (c.responseCode != 200) error("Download failed (${c.responseCode})")
            val total = c.contentLengthLong.takeIf { it > 0 }
            val tmp = File(target.path + ".part")
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total != null) _state.value = State.Downloading(done.toFloat() / total)
                    }
                }
            }
            check(tmp.renameTo(target)) { "Couldn't save the update" }
        } finally {
            c.disconnect()
        }
    }

    /** Hands the downloaded APK to Android's package installer. Call while Konnect is on screen. */
    fun installDownloaded() {
        val available = _state.value as? State.Available ?: run {
            KonnectApp.instance.connection.postMessage("Checking for the update first…")
            return
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            KonnectApp.instance.connection.postMessage("Allow Konnect to install apps, then tap Install again")
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        _state.value = State.Installing
        KonnectApp.instance.connection.postMessage("Konnect will close to finish updating, then you can reopen it")
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                val file = File(available.file)
                session.openWrite("konnect.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val pi = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(pi.intentSender)
            }
        }.onFailure {
            _state.value = State.Failed("Install failed: ${it.message}")
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit // the app restarts as the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = (_state.value as? State.Available) ?: State.Idle
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _state.value = State.Failed("This update was signed with a different key. Uninstall Konnect, then install the new APK manually.")
            else -> _state.value = State.Failed("Install failed${message?.let { ": $it" } ?: ""}")
        }
    }

    companion object {
        const val REPO = "rigatoni534/Konnect"
        private const val WORK = "konnect-update-check"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
            }
        }
    }
}

private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = KonnectApp.instance
        if (!app.prefs.settings.value.autoUpdateCheck) return Result.success()
        return when (app.updater.check(userInitiated = false)) {
            is Updater.State.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}

/** Receives the package installer's answer; shows the system confirmation when needed. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            return
        }
        KonnectApp.instance.updater.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
