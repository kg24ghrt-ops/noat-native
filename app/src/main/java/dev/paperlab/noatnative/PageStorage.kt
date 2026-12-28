package dev.paperlab.noatnative

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Persists the raw page file to `filesDir/page.noat` atomically.
 *
 * [save] writes a temp file in the same directory and renames it over the
 * target, so a crash mid-write never leaves a partially written page.noat.
 * [load] returns the bytes or null when the file is missing or unreadable.
 */
object PageStorage {
    private const val FILE_NAME = "page.noat"
    private const val TEMP_NAME = "$FILE_NAME.tmp"

    /** Returns the page bytes, or null when missing, empty, or unreadable. */
    fun load(context: Context): ByteArray? {
        val file = File(context.filesDir, FILE_NAME)
        return if (file.exists() && file.length() > 0) {
            try {
                file.readBytes().takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            }
        } else null
    }

    /**
     * Writes [bytes] to page.noat via a temp file in the same directory then an
     * atomic rename. Returns true on success, false on any IO error.
     */
    fun save(context: Context, bytes: ByteArray): Boolean {
        val dir = context.filesDir
        val target = File(dir, FILE_NAME)
        val temp = File(dir, TEMP_NAME)
        var out: FileOutputStream? = null
        return try {
            out = FileOutputStream(temp)
            out.use { it.write(bytes) }
            temp.renameTo(target)
        } catch (_: Exception) {
            false
        } finally {
            out?.close()
            if (temp.exists()) temp.delete()
        }
    }
}
