package dev.paperlab.noatnative

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Splits a polyline into drawing chunks whose bounding box (width and height)
 * stays within [maxExtent] (default 256 px), so each chunk can be culled
 * independently against the canvas clip instead of replaying a whole long
 * stroke for a small dirty rect.
 *
 * - Consecutive chunks share their boundary point, so there are no gaps
 *   between chunks when they are drawn separately.
 * - A single segment longer than [maxExtent] is subdivided into equal parts
 *   by interpolating points; interpolated points are constructed with
 *   [toPoint] and exist only in the returned chunks, never in the caller's
 *   point list (never in [StrokeData]/[FinishedStrokeGeometry.points]).
 * - Empty input yields no chunks; a single point yields one chunk.
 *
 * Pure Kotlin: no Android types. Callers supply x/y extractors and a point
 * factory, so the same function serves tests and the Canvas renderer.
 *
 * @param points the polyline to split
 * @param maxExtent maximum allowed width and height of a chunk's bounds
 * @param x extractor for the horizontal coordinate
 * @param y extractor for the vertical coordinate
 * @param toPoint constructs a point from interpolated coordinates
 * @return the chunks, in order, each a sub-list whose first point (except the
 *   first chunk's) is the previous chunk's last point
 */
const val DEFAULT_MAX_EXTENT: Float = 256f

fun <P> chunk(
    points: List<P>,
    maxExtent: Float = DEFAULT_MAX_EXTENT,
    x: (P) -> Float,
    y: (P) -> Float,
    toPoint: (Float, Float) -> P
): List<List<P>> {
    val n = points.size
    if (n == 0) return emptyList()
    if (n == 1) return listOf(listOf(points[0]))

    // Stage 1: subdivide segments longer than maxExtent into equal parts so
    // that no sub-segment alone can exceed the extent budget. Extent is
    // always at most Euclidean length, so sub-segment length <= maxExtent
    // guarantees sub-segment extent <= maxExtent.
    val flat = ArrayList<P>(n)
    flat.add(points[0])
    for (i in 1 until n) {
        val x0 = x(points[i - 1])
        val y0 = y(points[i - 1])
        val x1 = x(points[i])
        val y1 = y(points[i])
        val dx = x1 - x0
        val dy = y1 - y0
        val len = sqrt(dx * dx + dy * dy)
        if (len > maxExtent) {
            val parts = kotlin.math.ceil((len / maxExtent).toDouble()).toInt()
            for (k in 1 until parts) {
                val t = k / parts.toFloat()
                flat.add(toPoint(x0 + dx * t, y0 + dy * t))
            }
        }
        flat.add(points[i])
    }

    // Stage 2: greedy accumulation; a point joins the current chunk only when
    // the chunk's extent stays within maxExtent. Otherwise the current chunk
    // is closed and a new one opens with the shared boundary point.
    val chunks = ArrayList<List<P>>()
    var current = ArrayList<P>()
    current.add(flat[0])
    var minX = x(flat[0])
    var maxX = minX
    var minY = y(flat[0])
    var maxY = minY

    for (i in 1 until flat.size) {
        val px = x(flat[i])
        val py = y(flat[i])
        val nextMinX = min(minX, px)
        val nextMaxX = max(maxX, px)
        val nextMinY = min(minY, py)
        val nextMaxY = max(maxY, py)
        if (nextMaxX - nextMinX <= maxExtent && nextMaxY - nextMinY <= maxExtent) {
            current.add(flat[i])
            minX = nextMinX
            maxX = nextMaxX
            minY = nextMinY
            maxY = nextMaxY
        } else {
            chunks.add(current)
            val boundary = flat[i - 1]
            val bx = x(boundary)
            val by = y(boundary)
            current = ArrayList(2)
            current.add(boundary)
            current.add(flat[i])
            minX = min(bx, px)
            maxX = max(bx, px)
            minY = min(by, py)
            maxY = max(by, py)
        }
    }
    chunks.add(current)
    return chunks
}
