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
    private val minCutoffHz: Float = 1.5f,
    private val beta: Float = 0.02f,
    private val derivativeCutoffHz: Float = 1.0f
) {
    /** Reset for a new stroke. */
    fun reset() {
        // Implemented in the F3 geometry lane.
    }

    /**
     * Feeds one captured point (page units, [eventTimeMs] milliseconds) and
     * returns the smoothed point. Passthrough in the contract stub.
     */
    fun add(x: Float, y: Float, eventTimeMs: Long): StrokeOutline.Pt = StrokeOutline.Pt(x, y)
}
