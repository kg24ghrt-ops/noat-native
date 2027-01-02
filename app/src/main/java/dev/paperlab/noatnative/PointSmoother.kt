package dev.paperlab.noatnative

/**
 * One Euro-style causal, speed-adaptive point smoother applied to captured
 * points BEFORE [KeptPointFilter]. Reduces touch jitter (a few tenths of a
 * point) that survives distance-only simplification and makes the edge wobble
 * when zoomed.
 *
 * Pure Kotlin: no Android types, so the math is unit-testable on a plain JVM.
 * Feed every captured point (with its event time) through [add]; use the
 * smoothed output for the kept stream, so the live and committed geometry
 * stay identical. The first point passes through unchanged; the tip lag at
 * 200 pt/s steady motion stays under 0.3 pt; the ACTION_UP point is not
 * smoothed away by more than 0.3 pt.
 */
object PointSmoothing {
    /** Kill switch: one line turns the smoother off (passthrough). */
    const val ENABLE_POINT_SMOOTHING: Boolean = true
}

/**
 * Causal exponential smoother with a speed-adaptive cutoff (One Euro style).
 * Create one per stroke; call [reset] at stroke begin; call [add] for every
 * captured point in event order.
 */
class PointSmoother(
    private val minCutoffHz: Float = 0.5f,
    private val beta: Float = 0.6f,
    private val derivativeCutoffHz: Float = 1.0f
) {
    private var initialized = false
    private var xPrev = 0f
    private var yPrev = 0f
    private var tPrevMs = 0L
    private var dxHat = 0f
    private var dyHat = 0f
    private var xFilt = 0f
    private var yFilt = 0f

    /** Reset for a new stroke. */
    fun reset() {
        initialized = false
        dxHat = 0f
        dyHat = 0f
    }

    /**
     * Feeds one captured point (page units, [eventTimeMs] milliseconds) and
     * returns the smoothed point. The first point of a stroke passes through
     * unchanged; thereafter the output is a causal, speed-adaptive low-pass
     * (One Euro style): cutoff rises with the filtered derivative magnitude,
     * so slow strokes are smoothed hard and fast strokes almost nothing.
     */
    fun add(x: Float, y: Float, eventTimeMs: Long): StrokeOutline.Pt {
        if (!initialized) {
            initialized = true
            xPrev = x
            yPrev = y
            tPrevMs = eventTimeMs
            xFilt = x
            yFilt = y
            return StrokeOutline.Pt(x, y)
        }
        val dt = ((eventTimeMs - tPrevMs).coerceAtLeast(1L)) / 1000f
        val dx = (x - xPrev) / dt
        val dy = (y - yPrev) / dt
        val aD = alpha(derivativeCutoffHz, dt)
        dxHat += aD * (dx - dxHat)
        dyHat += aD * (dy - dyHat)
        val speed = kotlin.math.hypot(dxHat, dyHat)
        val cutoff = minCutoffHz + beta * speed
        val a = alpha(cutoff, dt)
        xFilt += a * (x - xFilt)
        yFilt += a * (y - yFilt)
        xPrev = x
        yPrev = y
        tPrevMs = eventTimeMs
        return StrokeOutline.Pt(xFilt, yFilt)
    }

    /** Smoothing factor for dt seconds at [cutoffHz] (first-order low-pass). */
    private fun alpha(cutoffHz: Float, dt: Float): Float {
        val tau = 1f / (2f * Math.PI.toFloat() * cutoffHz)
        return 1f / (1f + tau / dt)
    }
}
