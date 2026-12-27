package dev.paperlab.noatnative

import kotlin.math.sqrt

/**
 * Pure hit-testing for the stroke eraser.
 *
 * No Android types: fully unit-testable on a plain JVM. Callers supply the
 * stroke's simplified polyline (page coordinates) via x/y extractors, just
 * like [Simplify].
 *
 * @param points the stroke's simplified polyline
 * @param x extractor for the horizontal coordinate
 * @param y extractor for the vertical coordinate
 * @param bounds the stroke's bounding rect, already expanded by half the
 *   stroke width
 * @param touchX, touchY the touch point in page coordinates
 * @param radius the eraser radius
 * @return true when the touch point comes within [radius] of the polyline --
 *   either vertex or segment. [bounds] expanded by [radius] rejects the
 *   stroke before the per-segment distance test.
 */
object Eraser {
    /**
     * Generates the intermediate points that fill the gap from (x1, y1) to (x2, y2)
     * at a maximum step of [maxStep], so a fast swipe never leaves a gap between
     * touch samples where a stroke could be missed. Does not include (x1, y1);
     * includes (x2, y2) as the final point when at least one step fits.
     *
     * @return an empty list when the distance is at most [maxStep].
     */
    fun intermediatePoints(x1: Float, y1: Float, x2: Float, y2: Float, maxStep: Float): List<Pair<Float, Float>> {
        val dx = x2 - x1
        val dy = y2 - y1
        val dist = sqrt(dx * dx + dy * dy)
        if (dist <= maxStep) return emptyList()
        val steps = ((dist / maxStep) + 0.999f).toInt()
        return (1 until steps).map { i ->
            val t = i / steps.toFloat()
            (x1 + dx * t) to (y1 + dy * t)
        }
    }

    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    fun <T> touches(
        points: List<T>,
        x: (T) -> Float,
        y: (T) -> Float,
        bounds: Bounds,
        touchX: Float,
        touchY: Float,
        radius: Float
    ): Boolean {
        if (points.isEmpty()) return false

        // Quick reject: the radius neighborhood of the touch point cannot
        // reach the stroke's bounds.
        if (touchX < bounds.left - radius || touchX > bounds.right + radius ||
            touchY < bounds.top - radius || touchY > bounds.bottom + radius) {
            return false
        }

        // Any vertex within radius hits.
        for (p in points) {
            if (distanceSquared(x(p), y(p), touchX, touchY) <= radius * radius) return true
        }

        // Any segment passing within radius hits (covers near-segment touches
        // that are not near a vertex).
        for (i in 1 until points.size) {
            if (pointToSegmentDistanceSquared(
                    touchX, touchY,
                    x(points[i - 1]), y(points[i - 1]),
                    x(points[i]), y(points[i])) <= radius * radius) {
                return true
            }
        }

        return false
    }

    private fun distanceSquared(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        return dx * dx + dy * dy
    }

    /** Squared distance from (px, py) to the segment (x1, y1)-(x2, y2). */
    private fun pointToSegmentDistanceSquared(
        px: Float, py: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float
    ): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        return if (lenSq == 0f) {
            distanceSquared(px, py, x1, y1)
        } else {
            var t = ((px - x1) * dx + (py - y1) * dy) / lenSq
            t = t.coerceIn(0f, 1f)
            val cx = x1 + t * dx
            val cy = y1 + t * dy
            return distanceSquared(px, py, cx, cy)
        }
    }
}
