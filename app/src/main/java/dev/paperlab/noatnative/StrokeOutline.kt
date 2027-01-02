package dev.paperlab.noatnative

import kotlin.math.sqrt

/**
 * Pure outline geometry for a variable-width stroke. No Android types.
 *
 * From kept points and per-point width bytes, builds:
 * - a smoothed normal per kept point (average of adjacent segment tangents,
 *   endpoints use their single segment),
 * - left/right offset points at half width,
 * - round caps at both ends,
 * - the bounding box inflated by the maximum half width.
 *
 * The renderer turns [Result] into one retained [android.graphics.Path] per
 * chunk, drawn FILL with antialiasing. The outline is always a single closed
 * loop (or a filled round dot for a single point), and its bounds contain it.
 */
object StrokeOutline {
    /** A pure page-space point. */
    data class Pt(val x: Float, val y: Float)

    /** Pure bounding box. */
    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Result of building the outline. */
    data class Result(
        /** Left side, start -> end. */
        val left: List<Pt>,
        /** Right side, start -> end. */
        val right: List<Pt>,
        /** Start round-cap center and radius (half width of the first point). */
        val startCenter: Pt,
        val startRadius: Float,
        /** End round-cap center and radius (half width of the last point). */
        val endCenter: Pt,
        val endRadius: Float,
        /** Bounding box of the whole outline (finite, closed, contains it). */
        val bounds: Bounds,
        /**
         * Per-point half widths (0..n-1), used by the inner-rail join decision at
         * tight turns. Empty in synthetic test fixtures built by hand.
         */
        val halfWidths: List<Float> = emptyList()
    ) {
        /** True when the outline has no area (empty input). */
        val isEmpty: Boolean
            get() = left.isEmpty()
    }

    private const val EPS: Float = 1e-4f

    /**
     * Builds the outline of [pts] with per-point [widthBytes] (0..255, parallel
     * to [pts]). Missing width entries use the mid-range byte (base width).
     */
    fun build(pts: List<Pt>, widthBytes: List<Int>): Result {
        val n = pts.size
        if (n == 0) {
            return Result(
                emptyList(), emptyList(),
                Pt(0f, 0f), 0f, Pt(0f, 0f), 0f,
                Bounds(0f, 0f, 0f, 0f)
            )
        }

        val halfWidths = FloatArray(n)
        var maxHalf = 0f
        for (i in 0 until n) {
            val b = if (i < widthBytes.size) widthBytes[i] else SpeedWidth.BASE_BYTE
            halfWidths[i] = SpeedWidth.byteToHalfWidthPt(b)
            maxHalf = kotlin.math.max(maxHalf, halfWidths[i])
        }

        // Smoothed unit normal per kept point (rotate +90 of the smoothed tangent).
        val nx = FloatArray(n)
        val ny = FloatArray(n)
        for (i in 0 until n) {
            val d = segmentDirection(pts, n, i)
            nx[i] = -d.y
            ny[i] = d.x
        }

        val left = MutableList(n) { Pt(0f, 0f) }
        val right = MutableList(n) { Pt(0f, 0f) }
        for (i in 0 until n) {
            left[i] = Pt(pts[i].x - nx[i] * halfWidths[i], pts[i].y - ny[i] * halfWidths[i])
            right[i] = Pt(pts[i].x + nx[i] * halfWidths[i], pts[i].y + ny[i] * halfWidths[i])
        }

        // Bounding box over all offset points, inflated by the maximum half width.
        var minX = left[0].x
        var maxX = left[0].x
        var minY = left[0].y
        var maxY = left[0].y
        for (i in 0 until n) {
            minX = kotlin.math.min(minX, kotlin.math.min(left[i].x, right[i].x))
            maxX = kotlin.math.max(maxX, kotlin.math.max(left[i].x, right[i].x))
            minY = kotlin.math.min(minY, kotlin.math.min(left[i].y, right[i].y))
            maxY = kotlin.math.max(maxY, kotlin.math.max(left[i].y, right[i].y))
        }
        val bounds = Bounds(minX - maxHalf, minY - maxHalf, maxX + maxHalf, maxY + maxHalf)

        return Result(
            left, right,
            Pt(pts[0].x, pts[0].y), halfWidths[0],
            Pt(pts[n - 1].x, pts[n - 1].y), halfWidths[n - 1],
            bounds,
            halfWidths.toList()
        )
    }

    /**
     * Unit direction of the smoothed tangent at index [i]: for an internal
     * point it is the normalized sum of the unit tangents to its neighbors;
     * endpoints use their single segment. Returns (0,0) for a single point.
     */
    private fun segmentDirection(pts: List<Pt>, n: Int, i: Int): Pt {
        val prev = if (i > 0) unit(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y) else Pt(0f, 0f)
        val next = if (i < n - 1) unit(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y) else Pt(0f, 0f)
        var dx = prev.x + next.x
        var dy = prev.y + next.y
        val len = sqrt(dx * dx + dy * dy)
        return if (len < EPS) {
            if (n > 1) unit(pts[1].x - pts[0].x, pts[1].y - pts[0].y) else Pt(0f, 0f)
        } else Pt(dx / len, dy / len)
    }

    private fun unit(dx: Float, dy: Float): Pt {
        val len = sqrt(dx * dx + dy * dy)
        return if (len < 1e-6f) Pt(0f, 0f) else Pt(dx / len, dy / len)
    }
}
