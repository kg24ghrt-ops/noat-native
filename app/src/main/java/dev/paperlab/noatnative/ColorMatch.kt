package dev.paperlab.noatnative

/**
 * Pure color-tolerance comparison: each channel (including alpha) must match
 * within [TOLERANCE] (8/255). Used to verify the device-probe render output.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 */
object ColorMatch {
    /** Per-channel tolerance: 8/255 ≈ 0.031. */
    const val TOLERANCE: Float = 8f / 255f

    /**
     * True when every channel of [a] and [b] (r, g, b, a in 0..1) differs by
     * at most [TOLERANCE].
     */
    fun matches(a: FloatArray, b: FloatArray): Boolean {
        if (a.size != 4 || b.size != 4) return false
        for (i in 0 until 4) {
            if (kotlin.math.abs(a[i] - b[i]) > TOLERANCE) return false
        }
        return true
    }

    /** True when the single luminance channel differs by at most [TOLERANCE]. */
    fun matchesLuminance(aLuma: Float, bLuma: Float): Boolean =
        kotlin.math.abs(aLuma - bLuma) <= TOLERANCE
}
