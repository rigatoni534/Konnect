package com.konnect.app.transfer

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/** A file being written; call [commit] when complete or [discard] to remove the partial file. */
internal class FileTarget(
    val name: String,
    val out: OutputStream,
    private val onCommit: () -> Uri,
    private val onDiscard: () -> Unit,
) {
    fun commit(): Uri = onCommit()
    fun discard() = onDiscard()
}

/**
 * Creates the destination for a received file: a MediaStore entry in Download/Konnect (or
 * Pictures/Konnect for gallery photos) with IS_PENDING=1 on Android 10+, or a plain file in the
 * public folder (falling back to the app's own external folder when that isn't writable) before.
 */
internal object FileStore {
    const val FOLDER = "Konnect"
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun authority(context: Context) = context.packageName + ".files"

    @Throws(IOException::class)
    fun create(context: Context, rawName: String, mime: String, gallery: Boolean): FileTarget {
        val clean = FileChunks.sanitizeName(rawName)
        val image = gallery && mime.startsWith("image/")
        return if (Build.VERSION.SDK_INT >= 29) createMediaStore(context, clean, mime, image)
        else createLegacy(context, clean, image)
    }

    @androidx.annotation.RequiresApi(29)
    private fun createMediaStore(context: Context, name: String, mime: String, image: Boolean): FileTarget {
        val resolver = context.contentResolver
        val collection = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val folder = (if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS) + "/" + FOLDER
        val unique = reserveName(name) { candidate -> existsInMediaStore(context, collection, folder, candidate) }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, unique)
            put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(collection, values)
        } catch (e: Exception) {
            inFlight.remove(unique)
            throw IOException("Couldn't create the file: ${e.message}", e)
        } ?: run { inFlight.remove(unique); throw IOException("Couldn't create the file") }
        val out = try {
            resolver.openOutputStream(uri) ?: throw IOException("Couldn't open the file")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            inFlight.remove(unique)
            throw if (e is IOException) e else IOException(e.message, e)
        }
        return FileTarget(
            unique, out,
            onCommit = {
                try {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                } finally {
                    inFlight.remove(unique)
                }
                uri
            },
            onDiscard = {
                runCatching { resolver.delete(uri, null, null) }
                inFlight.remove(unique)
            },
        )
    }

    private fun existsInMediaStore(context: Context, collection: Uri, folder: String, name: String): Boolean = try {
        val args = Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?")
            putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(name, "$folder/"))
            if (Build.VERSION.SDK_INT >= 30) putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { it.count > 0 } ?: false
    } catch (e: Exception) {
        false
    }

    private fun createLegacy(context: Context, name: String, image: Boolean): FileTarget {
        @Suppress("DEPRECATION")
        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS),
            FOLDER,
        )
        val dir = if (publicDir.isDirectory || publicDir.mkdirs()) publicDir else null
        val target = if (dir != null && dir.canWrite()) dir
        else context.getExternalFilesDir(if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS)
            ?.let { File(it, FOLDER) }?.also { it.mkdirs() }
            ?: throw IOException("No storage available")
        val unique = reserveName(name) { File(target, it).exists() }
        val file = File(target, unique)
        val out = try {
            FileOutputStream(file)
        } catch (e: Exception) {
            inFlight.remove(unique)
            throw IOException("Couldn't create the file: ${e.message}", e)
        }
        return FileTarget(
            unique, out,
            onCommit = {
                inFlight.remove(unique)
                runCatching { MediaScannerConnection.scanFile(context, arrayOf(file.path), null, null) }
                FileProvider.getUriForFile(context, authority(context), file)
            },
            onDiscard = {
                file.delete()
                inFlight.remove(unique)
            },
        )
    }

    /** Picks a name that's neither on disk nor being written by another transfer, and reserves it. */
    private fun reserveName(name: String, exists: (String) -> Boolean): String {
        while (true) {
            val candidate = FileChunks.uniqueName(name) { it in inFlight || exists(it) }
            if (inFlight.add(candidate)) return candidate
        }
    }
}
