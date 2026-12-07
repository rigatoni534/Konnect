package com.konnect.app.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permissions used by the Konnect 3.1 features, and whether they're granted. */
object Permissions {
    /** Read and send texts; contacts for names. */
    val SMS = arrayOf(
        Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_CONTACTS,
    )

    /** Ringing/active state, the caller's number, declining, and contacts for names. */
    val CALLS = arrayOf(
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_CONTACTS,
    )

    /** Photos for the gallery, depending on the Android version. */
    val PHOTOS: Array<String>
        get() = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasTelephony(context: Context) =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun smsGranted(context: Context) = hasTelephony(context) &&
        granted(context, Manifest.permission.READ_SMS) && granted(context, Manifest.permission.SEND_SMS)

    fun callsGranted(context: Context) =
        hasTelephony(context) &&
            granted(context, Manifest.permission.READ_PHONE_STATE)

    /** Full or partial ("selected photos") access. */
    fun photosGranted(context: Context) = PHOTOS.any { granted(context, it) }

    fun contactsGranted(context: Context) = granted(context, Manifest.permission.READ_CONTACTS)
}
