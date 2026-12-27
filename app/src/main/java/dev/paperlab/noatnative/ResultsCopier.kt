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
 * and PSS. No key is emitted twice and the object is wrapped in braces exactly
 * once, so the result is always valid JSON.
 */
class ResultsCopier(
    private val context: Context,
    private val tracker: FrameStatsTracker,
    private val renderer: StrokeRenderer
) {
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
            memoryInfo.totalPss.toLong()
        )
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("noat_metrics", json))
        Toast.makeText(context, "Results copied", Toast.LENGTH_SHORT).show()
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
            pssKb: Long
        ): String =
            buildString {
                append('{')
                append(stats.toJsonFields())
                append(',')
                append("\"inputDelayMs\":").append(inputDelayMs).append(',')
                append("\"strokeCount\":").append(strokeCount).append(',')
                append("\"pointCountRaw\":").append(pointCountRaw).append(',')
                append("\"pointCountKept\":").append(pointCountKept).append(',')
                append("\"pssKb\":").append(pssKb)
                append('}')
            }
    }
}
