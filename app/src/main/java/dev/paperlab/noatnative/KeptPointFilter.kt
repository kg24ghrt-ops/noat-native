package dev.paperlab.noatnative

/**
 * Incremental simplification filter for live captured points — the single
 * source of truth for which points become ink.
 *
 * Every raw captured point is passed through [add]; the point is KEPT when it
 * is farther than [tolerance] (page units) from the last kept point (or when
 * it is the first point of the stroke). Kept points, with their width bytes,
 * are exactly the points used to build the live outline AND the committed
 * stroke geometry — the live surface is fed kept slices via [pointsInRange],
 * so the stroke does not change shape on lift.
 *
 * Pure Kotlin: no Android types, so the selection logic is unit-testable on a
 * plain JVM. [LiveStrokeSurface] receives kept points only.
 */
class KeptPointFilter(private val tolerance: Float = SIMPLIFY_TOLERANCE_PT) {

    private val kept = ArrayList<LivePoint>()

    /** The kept points of the current stroke, in order (internal objects — do not mutate). */
    val keptPoints: List<LivePoint>
        get() = kept

    /** Number of kept points so far. Used by callers to slice newly kept ranges. */
    val keptCount: Int
        get() = kept.size

    /** Clears the filter for a new stroke. */
    fun reset() {
        kept.clear()
    }

    /**
     * Considers one captured point. Returns true and appends it to the kept
     * sequence when it is farther than [tolerance] from the last kept point
     * (or when it is the first point); returns false when it is rejected by
     * simplification.
     */
    fun add(point: LivePoint): Boolean {
        val last = kept.lastOrNull()
        if (last == null) {
            kept.add(point)
            return true
        }
        val dx = point.x - last.x
        val dy = point.y - last.y
        if (kotlin.math.sqrt(dx * dx + dy * dy) > tolerance) {
            kept.add(point)
            return true
        }
        return false
    }

    /**
     * Returns the kept points in [fromIndex, toIndex) as a fresh list.
     * [toIndex] is clamped to the current kept count, so callers racing a
     * reset get an empty result instead of an exception.
     */
    fun pointsInRange(fromIndex: Int, toIndex: Int): List<LivePoint> {
        val from = fromIndex.coerceIn(0, kept.size)
        val to = toIndex.coerceIn(from, kept.size)
        if (from == to) return emptyList()
        return kept.subList(from, to).toList()
    }
}
