package dev.paperlab.noatnative

/**
 * Pure description of the draw ops for a stroke outline, with no Android
 * types. Built by the F3 geometry lane; replayed into a [android.graphics.Path]
 * by [StrokeBuilder].
 *
 * The outline loop is: round start cap -> right side (start -> end) -> round
 * end cap -> left side (end -> start) -> close. Each side is a smooth curve
 * THROUGH the offset edge points (midpoint-quadratic scheme), never through
 * the spine points. Tight turns (angle over ~60 degrees, or where the inner
 * offset would fold over itself) become round joins on the inside edge —
 * an arc of the half-width radius centered on the spine vertex.
 */

/** One op of an outline loop. All coordinates are page units. */
sealed class OutlineOp

/** Move the current point to ([x], [y]); starts the loop. */
data class OpMoveTo(val x: Float, val y: Float) : OutlineOp()

/** Straight line to ([x], [y]). */
data class OpLineTo(val x: Float, val y: Float) : OutlineOp()

/** Quadratic Bezier to ([x], [y]) with control point ([cx], [cy]). */
data class OpQuadTo(val cx: Float, val cy: Float, val x: Float, val y: Float) : OutlineOp()

/**
 * Arc of radius [radius] centered on ([centerX], [centerY]) from
 * [startAngleDeg], sweeping [sweepAngleDeg] (degrees, both in the
 * android.graphics [Path.arcTo] convention).
 */
data class OpArc(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float
) : OutlineOp()

/** Close the loop. */
class OpClose : OutlineOp()

/**
 * Computes the op sequence for the outline built from [result] (offset edge
 * points, caps, bounds). Pure; no Android types. The F3 geometry lane
 * implements the body; the stub fails fast so callers never silently get an
 * empty loop.
 */
object OutlineOps {
    /** Builds the outline op sequence for [result]. */
    fun build(result: StrokeOutline.Result): List<OutlineOp> =
        throw UnsupportedOperationException("implemented in the F3 geometry lane")
}
