package dev.paperlab.noatnative

import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.os.Debug
import android.widget.Toast

/**
 * Builds the "Copy results" JSON payload and puts it on the clipboard.
 *
 * The payload is [FrameStats.toJsonFields()] followed by the per-page fields the
 * frame stats do not cover: input delay, stroke count, raw/kept point totals,
 * PSS, and the save/load timings and file size. No key is emitted twice and the
 * object is wrapped in braces exactly once, so the result is always valid JSON.
 */
class ResultsCopier(
    private val context: Context,
    private val tracker: FrameStatsTracker,
    private val renderer: StrokeRenderer
) {
    /** Milliseconds the last save took (snapshot + encode + write), or -1 when nothing has been saved yet. */
    var lastSaveMs: Long = -1
        private set

    /** Milliseconds the last encode took (snapshotPage + PageFile.encode), or -1 when nothing has been saved yet. */
    var lastEncodeMs: Long = -1
        private set

    /** Milliseconds the last write took (PageStorage.save including fsync and rename), or -1 when nothing has been saved yet. */
    var lastWriteMs: Long = -1
        private set

    /** Milliseconds the last load took (read + decode + rebuild), or -1 when nothing has been loaded yet. */
    var lastLoadMs: Long = -1
        private set

    /** Bytes of the last saved or loaded page file, or -1 when none yet. */
    var lastFileBytes: Long = -1
        private set

    /** Records a completed save so [copy] can report it. */
    fun onSave(saveMs: Long, encodeMs: Long, writeMs: Long, fileBytes: Long) {
        lastSaveMs = saveMs
        lastEncodeMs = encodeMs
        lastWriteMs = writeMs
        lastFileBytes = fileBytes
    }

    /** Records a completed load so [copy] can report it. */
    fun onLoad(loadMs: Long, fileBytes: Long) {
        lastLoadMs = loadMs
        lastFileBytes = fileBytes
    }

    fun copy() {
        val m = tracker.snapshot()
        val memoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memoryInfo)
        val json = buildJson(
            m,
            renderer.lastInputDelayMs,
            renderer.finishedStrokes.size,
            renderer.pointCountRaw,
            renderer.pointCountKept,
            renderer.chunkCount,
            memoryInfo.totalPss.toLong(),
            lastSaveMs,
            lastEncodeMs,
            lastWriteMs,
            lastLoadMs,
            lastFileBytes
        )
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("noat_metrics", json))
        Toast.makeText(context, context.getString(R.string.results_copied), Toast.LENGTH_SHORT).show()
    }

    companion object {
        /**
         * Builds the full results JSON: [stats.toJsonFields()] plus the extra
         * per-page keys, wrapped in a single pair of braces. Pure and free of
         * Android types so it can be unit tested on the JVM.
         */
        fun buildJson(
            stats: FrameStats,
            inputDelayMs: Long,
            strokeCount: Int,
            pointCountRaw: Int,
            pointCountKept: Int,
            chunkCount: Int,
            pssKb: Long,
            saveMs: Long,
            encodeMs: Long,
            writeMs: Long,
            loadMs: Long,
            fileBytes: Long
        ): String =
            buildString {
                append('{')
                append(stats.toJsonFields())
                append(',')
                append("\"inputDelayMs\":").append(inputDelayMs).append(',')
                append("\"strokeCount\":").append(strokeCount).append(',')
                append("\"pointCountRaw\":").append(pointCountRaw).append(',')
                append("\"pointCountKept\":").append(pointCountKept).append(',')
                append("\"chunkCount\":").append(chunkCount).append(',')
                append("\"pssKb\":").append(pssKb).append(',')
                append("\"saveMs\":").append(saveMs).append(',')
                append("\"encodeMs\":").append(encodeMs).append(',')
                append("\"writeMs\":").append(writeMs).append(',')
                append("\"loadMs\":").append(loadMs).append(',')
                append("\"fileBytes\":").append(fileBytes)
                append('}')
            }
    }
}
