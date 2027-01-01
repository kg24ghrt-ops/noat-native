package dev.paperlab.noatnative

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Ramer–Douglas–Peucker polyline simplification.
 *
 * Pure Kotlin and generic over the point type: callers supply x/y extractors,
 * so no Android types leak in and the function is unit-testable on a plain JVM.
 * Keeps the first and last points.
 *
 * @param points the polyline to simplify
 * @param tolerance perpendicular-distance threshold, in pixels
 * @param x extractor for the horizontal coordinate
 * @param y extractor for the vertical coordinate
 * @return a subset of [points] (the original instances are reused)
 */
object Simplify {
    fun <T> simplify(
        points: List<T>,
        tolerance: Float,
        x: (T) -> Float,
        y: (T) -> Float
    ): List<T> {
        val n = points.size
        if (n <= 2) return points.toList()

        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true

        // Explicit stack of (start, end) index pairs; avoids recursion depth
        // issues on long strokes.
        val stack = ArrayList<Pair<Int, Int>>()
        stack.add(Pair(0, n - 1))
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeAt(stack.size - 1)
            var maxDist = tolerance
            var farthest = -1
            val x1 = x(points[start])
            val y1 = y(points[start])
            val x2 = x(points[end])
            val y2 = y(points[end])
            for (i in start + 1 until end) {
                val d = perpendicularDistance(x(points[i]), y(points[i]), x1, y1, x2, y2)
                if (d > maxDist) {
                    maxDist = d
                    farthest = i
                }
            }
            if (farthest != -1) {
                keep[farthest] = true
                stack.add(Pair(start, farthest))
                stack.add(Pair(farthest, end))
            }
        }

        return points.withIndex().filter { keep[it.index] }.map { it.value }
    }

    /**
     * Ramer–Douglas–Peucker simplification that carries a parallel [widths]
     * list (one byte per point) so the width stays aligned with each KEPT
     * point. Returns the kept points and the parallel kept widths.
     *
     * @param points the polyline to simplify
     * @param widths one width byte per point, parallel to [points]
     * @param tolerance perpendicular-distance threshold, in pixels
     * @param x extractor for the horizontal coordinate
     * @param y extractor for the vertical coordinate
     * @return a Pair of (kept points, kept widths), both subsets of the input
     */
    fun <T> simplifyWithWidths(
        points: List<T>,
        widths: List<Int>,
        tolerance: Float,
        x: (T) -> Float,
        y: (T) -> Float
    ): Pair<List<T>, List<Int>> {
        val n = points.size
        if (n <= 2) return Pair(points.toList(), widths.take(n).toList())

        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true

        val stack = ArrayList<Pair<Int, Int>>()
        stack.add(Pair(0, n - 1))
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeAt(stack.size - 1)
            var maxDist = tolerance
            var farthest = -1
            val x1 = x(points[start])
            val y1 = y(points[start])
            val x2 = x(points[end])
            val y2 = y(points[end])
            for (i in start + 1 until end) {
                val d = perpendicularDistance(x(points[i]), y(points[i]), x1, y1, x2, y2)
                if (d > maxDist) {
                    maxDist = d
                    farthest = i
                }
            }
            if (farthest != -1) {
                keep[farthest] = true
                stack.add(Pair(start, farthest))
                stack.add(Pair(farthest, end))
            }
        }

        val keptPoints = points.withIndex().filter { keep[it.index] }.map { it.value }
        val keptWidths = widths.withIndex().filter { keep[it.index] }.map { it.value }
        return Pair(keptPoints, keptWidths)
    }

    private fun perpendicularDistance(
        px: Float, py: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float
    ): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = sqrt(dx * dx + dy * dy)
        return if (len == 0f) {
            sqrt((px - x1) * (px - x1) + (py - y1) * (py - y1))
        } else {
            abs(dx * (py - y1) - dy * (px - x1)) / len
        }
    }

    /** Default simplification tolerance: 0.4 px. */
    const val DEFAULT_TOLERANCE_PX: Float = 0.4f
}
