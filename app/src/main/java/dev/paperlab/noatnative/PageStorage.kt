package dev.paperlab.noatnative

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Persists the raw page file to `filesDir/page.noat` atomically.
 *
 * [save] writes a temp file in the same directory, fsyncs it, then renames it
 * over the target, so a crash mid-write never leaves a partially written
 * page.noat. [load] returns the bytes or null when the file is missing or
 * unreadable.
 */
object PageStorage {
    private const val FILE_NAME = "page.noat"
    private const val TEMP_NAME = "$FILE_NAME.tmp"
    private const val BAD_NAME = "$FILE_NAME.bad"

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
     * Quarantines an invalid page.noat by renaming it to page.noat.bad,
     * replacing any older .bad file. Called when decode fails so the corrupt
     * file is preserved for inspection and cannot be overwritten on next save.
     */
    fun quarantineInvalid(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        val bad = File(context.filesDir, BAD_NAME)
        if (!file.exists()) return
        if (bad.exists()) bad.delete()
        file.renameTo(bad)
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
            out.use {
                it.write(bytes)
                it.fd.sync()
            }
            val renamed = temp.renameTo(target)
            // fsync the parent directory so the rename is durable across a crash/power loss.
            fsyncDirectory(dir)
            renamed
        } catch (_: Exception) {
            false
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /**
     * Best-effort fsync of the parent directory so a [renameTo] survives a crash.
     * Failure here does not affect the reported save result, which is determined
     * by the rename itself.
     */
    private fun fsyncDirectory(dir: File) {
        try {
            FileInputStream(dir).use { it.fd.sync() }
        } catch (_: Exception) {
            // Best effort only; some file systems cannot fsync a directory fd.
        }
    }
}
