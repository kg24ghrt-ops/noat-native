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

    private val intervals = mutableListOf<Long>() // frame intervals, ms
    private var lastTickMs: Long = -1

    fun onFrameTick() {
        val now = SystemClock.uptimeMillis()
        if (lastTickMs >= 0) {
            val interval = now - lastTickMs
            if (interval > 0) {
                intervals.add(interval)
                if (intervals.size > 2000) intervals.removeAt(0)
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
            frameCount = sorted.size
        )
    }

    fun reset() {
        intervals.clear()
        lastTickMs = -1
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
    val frameCount: Int
) {
    fun toJson(): String =
        """{"p50Ms":$p50Ms,"p90Ms":$p90Ms,"p99Ms":$p99Ms,"worstMs":$worstMs,"frameCount":$frameCount}"""
}
