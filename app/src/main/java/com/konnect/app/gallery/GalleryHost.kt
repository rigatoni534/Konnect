package com.konnect.app.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import com.konnect.app.KonnectApp
import com.konnect.app.core.GalleryItem
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.b64
import com.konnect.app.device.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/** Serves this device's photos to the other device (needs RemoteFeature.PHOTOS consent). */
class GalleryHost(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app get() = KonnectApp.instance

    /** GalleryRequest / GalleryFetch from the other device. */
    fun onPacket(p: Packet, peer: String) {
        when (p) {
            is Packet.GalleryRequest -> scope.launch {
                runCatching { page(p, peer) }.onFailure { Log.w(TAG, "Gallery page failed", it) }
            }
            is Packet.GalleryFetch -> scope.launch {
                runCatching { fetch(p, peer) }.onFailure { Log.w(TAG, "Gallery fetch failed", it) }
            }
            else -> Unit
        }
    }

    /** Consent and runtime permission; tells the viewer what's missing otherwise. */
    private fun allowed(peer: String): Boolean {
        if (!app.remoteHost.checkConsent(RemoteFeature.PHOTOS, peer)) return false
        if (!Permissions.photosGranted(context)) {
            app.connection.sendPacket(
                Packet.RemoteState(
                    RemoteFeature.PHOTOS, false,
                    "Allow photo access in Konnect on ${app.prefs.deviceName.value} (Settings → Permissions)",
                )
            )
            return false
        }
        return true
    }

    private fun page(req: Packet.GalleryRequest, peer: String) {
        if (!allowed(peer)) return
        val offset = req.offset.coerceAtLeast(0)
        val limit = req.limit.coerceIn(1, MAX_PAGE)
        val resolver = context.contentResolver
        val total = count(resolver)
        val items = ArrayList<GalleryItem>()
        var thumbBytes = 0
        val args = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media._ID))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.SIZE,
        )
        resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, args, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val taken = c.getLong(2)
                val thumb = thumbnail(resolver, id)
                // Keep each page well inside the 4 MiB frame limit; the viewer asks again from items.size.
                if (items.isNotEmpty() && thumbBytes + thumb.length > MAX_PAGE_BYTES) break
                thumbBytes += thumb.length
                items += GalleryItem(
                    id = id, name = c.getString(1) ?: "photo",
                    date = if (taken > 0) taken else c.getLong(3) * 1000,
                    width = c.getInt(4), height = c.getInt(5), size = c.getLong(6), thumb = thumb,
                )
            }
        }
        app.connection.sendPacket(Packet.RemoteState(RemoteFeature.PHOTOS, true))
        app.connection.sendPacket(Packet.GalleryPage(offset, items, total))
    }

    private fun count(resolver: ContentResolver): Int =
        resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), null, null, null)
            ?.use { it.count } ?: 0

    /** A <=256 px JPEG, base64; empty if the image can't be read. */
    private fun thumbnail(resolver: ContentResolver, id: Long): String {
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
        val bmp = loadThumb(resolver, uri) ?: return ""
        return try {
            val scaled = if (maxOf(bmp.width, bmp.height) > THUMB_PX) {
                val f = THUMB_PX.toFloat() / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
            } else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
            if (scaled !== bmp) scaled.recycle()
            bmp.recycle()
            out.toByteArray().b64()
        } catch (e: Exception) {
            ""
        }
    }

    private fun loadThumb(resolver: ContentResolver, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                return resolver.loadThumbnail(uri, Size(THUMB_PX, THUMB_PX), null)
            } catch (_: Exception) {
                // fall through to decoding the file
            }
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMB_PX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }

    private fun fetch(req: Packet.GalleryFetch, peer: String) {
        if (!allowed(peer)) return
        val ids = req.ids.distinct().take(MAX_FETCH)
        if (ids.isEmpty()) return
        app.connection.sendPacket(Packet.RemoteState(RemoteFeature.PHOTOS, true))
        app.transfers.sendGalleryImages(ids)
    }

    private companion object {
        const val TAG = "KonnectGallery"
        const val THUMB_PX = 256
        const val MAX_PAGE = 80
        const val MAX_PAGE_BYTES = 3 * 1024 * 1024
        const val MAX_FETCH = 200
    }
}
