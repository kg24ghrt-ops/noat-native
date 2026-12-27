package dev.paperlab.noatnative

import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.os.Debug
import android.widget.Toast

/**
 * Builds the "Copy results" JSON payload and puts it on the clipboard.
 *
 * The payload is [FrameStats.toJson()] followed by the per-page fields the
 * frame stats do not cover: input delay, stroke count, raw/kept point totals,
 * and PSS. No key is emitted twice.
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
        val json = buildString {
            append(m.toJson())
            append(',')
            append("\"inputDelayMs\":").append(renderer.lastInputDelayMs).append(',')
            append("\"strokeCount\":").append(renderer.finishedStrokes.size).append(',')
            append("\"pointCountRaw\":").append(renderer.pointCountRaw).append(',')
            append("\"pointCountKept\":").append(renderer.pointCountKept).append(',')
            append("\"pssKb\":").append(memoryInfo.totalPss)
            append('}')
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("noat_metrics", json))
        Toast.makeText(context, "Results copied", Toast.LENGTH_SHORT).show()
    }
}
