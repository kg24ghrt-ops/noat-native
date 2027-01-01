package dev.paperlab.noatnative

/**
 * Result of choosing the per-frame prediction window: how many of the most
 * recent captured points to redraw, plus how many predicted tail points to
 * append. Both counts are bounded so the per-frame work does not grow with
 * stroke length.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 */
data class PredictionWindowResult(
    /** Index (inclusive) of the first recent point to redraw, into the point list. */
    val recentFrom: Int,
    /** Number of most recent captured points to redraw this frame. */
    val recentCount: Int,
    /** Number of predicted tail points to append after the recent points. */
    val tailCount: Int,
    /** Total points (recent + tail) to draw this frame. */
    val totalCount: Int
)

/**
 * Pure function choosing the per-frame prediction window.
 *
 * @param totalPoints total captured points available for this stroke
 * @param maxRecentPoints maximum number of recent captured points to redraw (bound)
 * @param maxTailPoints maximum number of predicted tail points to append (bound)
 * @return a [PredictionWindowResult] whose [totalCount] never exceeds
 *   [maxRecentPoints] + [maxTailPoints], regardless of stroke length.
 */
object PredictionWindow {
    /** Choose the window for one frame. */
    fun select(
        totalPoints: Int,
        maxRecentPoints: Int,
        maxTailPoints: Int
    ): PredictionWindowResult {
        require(maxRecentPoints > 0) { "maxRecentPoints must be > 0, was $maxRecentPoints" }
        require(maxTailPoints >= 0) { "maxTailPoints must be >= 0, was $maxTailPoints" }
        val recentCount = kotlin.math.min(totalPoints.coerceAtLeast(0), maxRecentPoints)
        val recentFrom = totalPoints.coerceAtLeast(0) - recentCount
        val tailCount = maxTailPoints.coerceAtLeast(0)
        return PredictionWindowResult(
            recentFrom = recentFrom.coerceAtLeast(0),
            recentCount = recentCount,
            tailCount = tailCount,
            totalCount = recentCount + tailCount
        )
    }

    /** Default maximum recent points redrawn per frame. */
    const val DEFAULT_MAX_RECENT_POINTS: Int = 60

    /** Default maximum predicted tail points appended per frame. */
    const val DEFAULT_MAX_TAIL_POINTS: Int = 8
}
