package dev.paperlab.noatnative

import kotlin.math.max
import kotlin.math.min

/**
 * Bounding box of a polyline expanded by [width] / 2 on all sides,
 * as plain Floats with no Android types.
 */
data class StrokeBounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)

/**
 * Returns the bounds of [points] expanded by [width] / 2 on all sides.
 *
 * Pure and generic over the point type, like [chunk]: callers supply x/y
 * extractors, so no Android types leak in and the function is unit-testable
 * on a plain JVM. Returns null when [points] is empty.
 *
 * @param points the polyline to bound
 * @param width the stroke width; bounds expand by width / 2 on each side
 * @param x extractor for the horizontal coordinate
 * @param y extractor for the vertical coordinate
 */
fun <P> strokeBounds(
    points: List<P>,
    width: Float,
    x: (P) -> Float,
    y: (P) -> Float
): StrokeBounds? {
    if (points.isEmpty()) return null
    var minX = x(points[0])
    var maxX = minX
    var minY = y(points[0])
    var maxY = minY
    for (i in 1 until points.size) {
        val px = x(points[i])
        val py = y(points[i])
        minX = min(minX, px)
        maxX = max(maxX, px)
        minY = min(minY, py)
        maxY = max(maxY, py)
    }
    val half = width / 2f
    return StrokeBounds(minX - half, minY - half, maxX + half, maxY + half)
}
