package com.konnect.app.ui

import android.Manifest
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.konnect.app.KonnectApp
import com.konnect.app.service.KonnectService
import com.konnect.app.ui.theme.KonnectTheme

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // Bluetooth may have just been allowed: let the service (re)start its listeners.
            KonnectService.start(this)
            KonnectApp.instance.monitor.refresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        KonnectService.start(this)
        requestRuntimePermissions()
        setContent {
            KonnectTheme {
                KonnectRoot()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        KonnectApp.instance.monitor.refresh()
    }

    /**
     * Android only lets the focused app read the clipboard, so this is our chance to sync it
     * automatically. On a Chromebook this is the ChromeOS clipboard.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val app = KonnectApp.instance
        if (!app.prefs.settings.value.clipboardAutoSend) return
        val text = runCatching {
            getSystemService(ClipboardManager::class.java).primaryClip
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull()
        if (!text.isNullOrEmpty()) app.connection.sendClipboard(text, auto = true)
    }

    private fun requestRuntimePermissions() {
        val target = applicationInfo.targetSdkVersion
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33 && target >= 33) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            if (Build.VERSION.SDK_INT >= 31 && target >= 31) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
        }.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }
}
