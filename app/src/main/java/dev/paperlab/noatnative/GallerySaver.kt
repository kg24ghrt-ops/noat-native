package dev.paperlab.noatnative

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.media.MediaScannerConnection
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Exports the current page as a PNG into the system gallery, under `Pictures/noat`.
 *
 * - API 29+: [MediaStore] with [MediaStore.Images.Media.RELATIVE_PATH] set to
 *   `Pictures/noat` — no storage permission is needed and the image appears in
 *   the gallery as soon as it is inserted.
 * - API < 29: the legacy public directory `Pictures/noat`, followed by a media
 *   scan so the gallery picks it up; requires
 *   [android.Manifest.permission.WRITE_EXTERNAL_STORAGE], which the caller
 *   ([PageView]) requests and forwards the result to [onStoragePermissionResult].
 *
 * Encoding and MediaStore I/O run off the UI thread on a single background
 * thread so a save never janks the UI; [onResult] is always called on the main
 * thread. Plain Kotlin + Android framework only: no NDK, no Rust.
 */
class GallerySaver private constructor(
    context: Context,
    private val mainHandler: Handler
) {
    private val appContext = context.applicationContext

    /** One save at a time, off the UI thread. */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gallery-save").apply { isDaemon = true }
    }

    /** A save waiting for the WRITE_EXTERNAL_STORAGE grant (API < 29 only). */
    private var pending: Pair<Bitmap, (Boolean) -> Unit>? = null

    companion object {
        private const val NOAT_DIR = "noat"

        fun create(context: Context): GallerySaver =
            GallerySaver(context, Handler(Looper.getMainLooper()))
    }

    /**
     * Starts saving [bitmap] to the gallery. Returns [true] when the save is in
     * progress, [false] when the caller must first request
     * WRITE_EXTERNAL_STORAGE (API < 29 only) and then call
     * [onStoragePermissionResult].
     */
    fun save(bitmap: Bitmap, onResult: (Boolean) -> Unit): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            executor.execute {
                val ok = saveViaMediaStore(bitmap)
                mainHandler.post { onResult(ok) }
            }
            true
        } else if (appContext.checkSelfPermission(
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED) {
            executor.execute {
                val ok = saveLegacy(bitmap)
                mainHandler.post { onResult(ok) }
            }
            true
        } else {
            pending = bitmap to onResult
            false
        }
    }

    /**
     * Completes a pending save after the storage permission result. Calls
     * [onResult] with [false] when the permission was denied. No-op when no
     * save is pending.
     */
    fun onStoragePermissionResult(granted: Boolean) {
        val (bitmap, onResult) = pending ?: return
        pending = null
        if (granted) executor.execute {
            val ok = saveLegacy(bitmap)
            mainHandler.post { onResult(ok) }
        } else mainHandler.post { onResult(false) }
    }

    /** `noat-20261229-061530.png` style name, unique per second. */
    private fun fileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        return "noat-$stamp.png"
    }

    /** Inserts [bitmap] into the MediaStore under Pictures/noat and streams the PNG, deleting the row if encoding fails. */
    private fun saveViaMediaStore(bitmap: Bitmap): Boolean {
        var uri: android.net.Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName())
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                // Creates the Pictures/noat folder in the gallery when needed.
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$NOAT_DIR")
                put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            }
            uri = appContext.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            var compressed = false
            appContext.contentResolver.openOutputStream(uri)?.use { out ->
                compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!compressed) {
                appContext.contentResolver.delete(uri, null, null)
                uri = null
                false
            } else {
                true
            }
        } catch (_: Exception) {
            uri?.let { appContext.contentResolver.delete(it, null, null) }
            false
        }
    }

    /** Writes [bitmap] to Pictures/noat on legacy storage and scans it into the gallery. */
    @Suppress("DEPRECATION") // getExternalStoragePublicDirectory is the correct legacy path below API 29
    private fun saveLegacy(bitmap: Bitmap): Boolean {
        return try {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                NOAT_DIR
            )
            if (!dir.mkdirs() && !dir.isDirectory()) return false
            val file = File(dir, fileName())
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            MediaScannerConnection.scanFile(appContext, arrayOf(file.absolutePath), null, null)
            true
        } catch (_: Exception) {
            false
        }
    }
}
