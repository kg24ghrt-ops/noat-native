package dev.paperlab.noatnative

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors

/**
 * Saves the page off the UI thread (AGENTS rule 8: a save never blocks the
 * UI thread, and the background completion is posted to the main handler
 * before touching UI).
 *
 * [saveIfDirty] snapshots the page on the calling (main) thread, encodes and
 * writes on a background executor, then posts the result back to main. A
 * completed save marks the page clean ONLY for the revision it captured
 * ([StrokeStore.markSavedIfRevision]), so an edit made while a save was in
 * flight leaves the page dirty. Autosave is debounced [AUTOSAVE_DELAY_MS]
 * after the last change via [schedule].
 */
class PageSaver(
    private val context: Context,
    private val renderer: StrokeRenderer,
    private val results: ResultsCopier
) {
    private val saveExecutor =
        Executors.newSingleThreadExecutor { r -> Thread(r, "page-save").apply { isDaemon = true } }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autosaveRunnable = Runnable { saveIfDirty() }

    /** Debounced autosave: fires [AUTOSAVE_DELAY_MS] after the last call. */
    fun schedule() {
        mainHandler.removeCallbacks(autosaveRunnable)
        mainHandler.postDelayed(autosaveRunnable, AUTOSAVE_DELAY_MS)
    }

    /** Cancels a pending debounced autosave. */
    fun cancelPending() {
        mainHandler.removeCallbacks(autosaveRunnable)
    }

    /** Saves the page if dirty, off the UI thread. Never throws. */
    fun saveIfDirty() {
        if (!renderer.isDirty) return
        val snapshot = renderer.snapshotPage()
        val rev = renderer.revision
        saveExecutor.execute {
            try {
                val encodeStart = SystemClock.uptimeMillis()
                val bytes = PageFile.encode(snapshot.strokes, snapshot.texts)
                val encodeMs = SystemClock.uptimeMillis() - encodeStart
                val writeStart = SystemClock.uptimeMillis()
                val saved = PageStorage.save(context, bytes)
                val writeMs = SystemClock.uptimeMillis() - writeStart
                val saveMs = SystemClock.uptimeMillis() - encodeStart
                mainHandler.post {
                    if (saved) {
                        renderer.markSavedIfRevision(rev)
                        results.onSave(saveMs, encodeMs, writeMs, bytes.size.toLong())
                    } else {
                        results.onSave(saveMs, encodeMs, writeMs, -1)
                    }
                }
            } catch (_: Exception) {
                // Any failure (encode limits, unexpected IO, bug) is a failed
                // save: never mark saved, never crash the save thread. The
                // result is posted to main (AGENTS rule 8).
                mainHandler.post { results.onSave(-1L, -1L, -1L, -1L) }
            }
        }
    }
}

/** Debounce delay of the autosave after the last change (ms). */
const val AUTOSAVE_DELAY_MS: Long = 3000