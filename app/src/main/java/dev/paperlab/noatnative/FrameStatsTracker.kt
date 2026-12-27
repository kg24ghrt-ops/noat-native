package dev.paperlab.noatnative

/**
 * Measures real per-frame duration from android.view.FrameMetrics.TOTAL_DURATION
 * as reported by Window.OnFrameMetricsAvailableListener.
 *
 * Unlike callback-interval measurement, this never inflates frame time when the
 * user pauses drawing: idle produces no callbacks. The first-draw frame is
 * tracked separately and excluded from percentiles/worst/jank.
 *
 * Durations are milliseconds (Double). A fixed ring buffer holds the last 2000
 * frames with no per-callback allocation; sorting happens only in snapshot().
 */
private const val RING_CAPACITY = 2000

class FrameStatsTracker {

    private val ring = DoubleArray(RING_CAPACITY)
    private var ringCount = 0
    private var ringPos = 0

    private var totalFrames = 0L
    private var jankFrames = 0L
    private var firstDrawFrameMs: Double = FrameStats.FIRST_DRAW_FRAME
    /** True once the first-draw frame has been measured. */
    private var firstDrawSeen = false

    fun onFrame(durationMs: Double, isFirstDraw: Boolean) {
        totalFrames++
        if (isFirstDraw) {
            firstDrawFrameMs = durationMs
            firstDrawSeen = true
            return
        }
        ring[ringPos] = durationMs
        ringPos = (ringPos + 1) % RING_CAPACITY
        if (ringCount < RING_CAPACITY) ringCount++
        if (durationMs > 16.7) jankFrames++
    }

    fun snapshot(): FrameStats {
        val count = ringCount
        val buf = if (count == 0) emptyList<Double>() else ring.copyOf(count).sorted()
        // Percentiles cover the last 2000 frames; totalFrames and jankFrames cover everything since reset().
        val measuredFrames = totalFrames - (if (firstDrawSeen) 1L else 0L)
        val jankPercent = if (measuredFrames == 0L) 0.0 else jankFrames * 100.0 / measuredFrames
        return FrameStats(
            p50Ms = percentile(buf, 0.50),
            p90Ms = percentile(buf, 0.90),
            p99Ms = percentile(buf, 0.99),
            worstMs = buf.lastOrNull() ?: -1.0,
            frameCount = count,
            totalFrames = totalFrames,
            jankFrames = jankFrames,
            jankPercent = jankPercent,
            firstDrawFrameMs = firstDrawFrameMs
        )
    }

    fun reset() {
        ringCount = 0
        ringPos = 0
        totalFrames = 0
        jankFrames = 0
        firstDrawFrameMs = FrameStats.FIRST_DRAW_FRAME
    }

    private fun percentile(sorted: List<Double>, p: Double): Double {
        val n = sorted.size
        if (n == 0) return -1.0
        val idx = Math.ceil(p * n).toInt().coerceIn(1, n) - 1
        return sorted[idx]
    }
}

data class FrameStats(
    val p50Ms: Double,
    val p90Ms: Double,
    val p99Ms: Double,
    val worstMs: Double,
    val frameCount: Int,
    val totalFrames: Long,
    val jankFrames: Long,
    val jankPercent: Double,
    val firstDrawFrameMs: Double
) {
    companion object {
        /** Sentinel used when no first-draw frame has been measured yet. */
        const val FIRST_DRAW_FRAME = -1.0

        /** All-sentinel stats shown before any frame has been measured. */
        val EMPTY = FrameStats(
            FIRST_DRAW_FRAME, FIRST_DRAW_FRAME, FIRST_DRAW_FRAME, FIRST_DRAW_FRAME,
            0, 0, 0, 0.0, FIRST_DRAW_FRAME
        )
    }

    /** Comma-separated key/value pairs, without the surrounding braces. */
    fun toJsonFields(): String =
        buildString {
            append("\"p50Ms\":").append(p50Ms).append(',')
            append("\"p90Ms\":").append(p90Ms).append(',')
            append("\"p99Ms\":").append(p99Ms).append(',')
            append("\"worstMs\":").append(worstMs).append(',')
            append("\"frameCount\":").append(frameCount).append(',')
            append("\"totalFrames\":").append(totalFrames).append(',')
            append("\"jankFrames\":").append(jankFrames).append(',')
            append("\"jankPercent\":").append(jankPercent).append(',')
            append("\"firstDrawFrameMs\":").append(firstDrawFrameMs)
        }

    fun toJson(): String = "{" + toJsonFields() + "}"
}
