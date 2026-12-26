package dev.paperlab.noatnative

import android.os.SystemClock

/**
 * Collects frame timings from [android.view.Window.OnFrameMetricsAvailableListener]
 * and reports p50/p90/p99 plus worst frame time.
 *
 * Each listener callback is treated as one frame tick; the interval since the
 * previous tick is the frame time.
 */
class FrameMetricsTracker {

    private val intervals = mutableListOf<Long>() // frame intervals, ms (excludes first draw)
    private var lastTickMs: Long = -1
    private var firstDrawFrameMs: Long = FrameMetrics.FIRST_DRAW_FRAME

    fun onFrameTick() {
        val now = SystemClock.uptimeMillis()
        if (lastTickMs >= 0) {
            val interval = now - lastTickMs
            if (interval > 0) {
                if (firstDrawFrameMs == FrameMetrics.FIRST_DRAW_FRAME) {
                    // First measured frame is the first-draw frame; exclude it from percentiles/worst/jank.
                    firstDrawFrameMs = interval
                } else {
                    intervals.add(interval)
                    if (intervals.size > 2000) intervals.removeAt(0)
                }
            }
        }
        lastTickMs = now
    }

    fun snapshot(): FrameMetrics {
        val sorted = intervals.sorted()
        return FrameMetrics(
            p50Ms = percentile(sorted, 0.50),
            p90Ms = percentile(sorted, 0.90),
            p99Ms = percentile(sorted, 0.99),
            worstMs = sorted.lastOrNull() ?: 0L,
            frameCount = sorted.size,
            jankFrames = intervals.count { it > 16 }.toLong(),
            firstDrawFrameMs = firstDrawFrameMs
        )
    }

    fun reset() {
        intervals.clear()
        lastTickMs = -1
        firstDrawFrameMs = FrameMetrics.FIRST_DRAW_FRAME
    }

    private fun percentile(sorted: List<Long>, p: Double): Long {
        val n = sorted.size
        if (n == 0) return 0
        val idx = Math.ceil(p * n).toInt().coerceIn(1, n) - 1
        return sorted[idx]
    }
}

data class FrameMetrics(
    val p50Ms: Long,
    val p90Ms: Long,
    val p99Ms: Long,
    val worstMs: Long,
    val frameCount: Int,
    val jankFrames: Long,
    val firstDrawFrameMs: Long
) {
    companion object {
        /** Sentinel used when no first-draw frame has been measured yet. */
        const val FIRST_DRAW_FRAME = -1L
    }

    fun toJson(): String =
        """{"p50Ms":$p50Ms,"p90Ms":$p90Ms,"p99Ms":$p99Ms,"worstMs":$worstMs,"frameCount":$frameCount,"jankFrames":$jankFrames,"firstDrawFrameMs":$firstDrawFrameMs}"""
}
