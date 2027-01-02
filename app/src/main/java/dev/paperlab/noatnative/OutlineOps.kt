package dev.paperlab.noatnative

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure description of the draw ops for a stroke outline, with no Android
 * types. Built by the F3 geometry lane; replayed into a [android.graphics.Path]
 * by [StrokeBuilder].
 *
 * The outline loop is: round start cap -> right side (start -> end) -> round
 * end cap -> left side (end -> start) -> close. Each side is a smooth curve
 * THROUGH the offset edge points (midpoint-quadratic scheme), never through
 * the spine points. Tight turns (angle over ~60 degrees, or where the inner
 * offset would fold over itself) join the inner rail with a bounded round
 * join: a straight line to the rail endpoint on the incoming normal, then an
 * arc of the half-width radius centered on the spine vertex. Every emitted
 * join point stays within the half width of the spine vertex, so no join can
 * extend beyond the stroke body, no matter how close the turn is to 180
 * degrees. The outer side stays the smooth midpoint-quadratic curve.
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
 * points, caps, bounds). Pure; no Android types. The spine is recovered as
 * the per-point midpoint of the left/right offset points.
 */
object OutlineOps {
    private const val EPS: Float = 1e-5f

    /** Turn angle above which a vertex is treated as a tight turn (~60 degrees). */
    private const val TIGHT_TURN_RAD: Float = (60.0 * Math.PI / 180.0).toFloat()

    /** Minimum turn at which a folding inner offset also triggers the inner-rail join. */
    private const val FOLD_TURN_RAD: Float = (15.0 * Math.PI / 180.0).toFloat()

    /**
     * Safety-net bound for join points, as a multiple of the half width.
     * Joins are constructed at exactly one half width from the spine vertex;
     * this clamp only guards against future edits that loosen that.
     */
    internal const val JOIN_CLAMP_FACTOR: Float = 1.5f

    /** Builds the outline op sequence for [result]. Empty for an empty outline. */
    fun build(result: StrokeOutline.Result): List<OutlineOp> {
        val n = result.left.size
        if (n == 0) return emptyList()
        val spine = Array(n) {
            StrokeOutline.Pt(
                (result.left[it].x + result.right[it].x) / 2f,
                (result.left[it].y + result.right[it].y) / 2f
            )
        }
        val hw = FloatArray(n) { result.halfWidths.getOrElse(it) { result.startRadius } }

        // Signed turn angle at each internal spine vertex (atan2 of the cross
        // and the dot of the adjacent unit tangents, range (-PI, PI]).
        val turn = FloatArray(n)
        for (i in 1 until n - 1) {
            val tIn = unit(spine[i].x - spine[i - 1].x, spine[i].y - spine[i - 1].y)
            val tOut = unit(spine[i + 1].x - spine[i].x, spine[i + 1].y - spine[i].y)
            val cross = tIn.x * tOut.y - tIn.y * tOut.x
            val dot = tIn.x * tOut.x + tIn.y * tOut.y
            turn[i] = atan2(cross, dot)
        }

        val ops = ArrayList<OutlineOp>(n * 4 + 8)
        // Start cap: arc from left[0] to right[0], bulging away from the stroke.
        addCap(ops, spine[0], result.startRadius, result.left[0], result.right[0],
            spine[1].x - spine[0].x, spine[1].y - spine[0].y, includeMoveTo = true)
        // Right side: start -> end.
        addSide(ops, result.right, spine, hw, turn, sideSign = 1, forward = true)
        // End cap: arc from right[n-1] to left[n-1], bulging away.
        addCap(ops, spine[n - 1], result.endRadius, result.right[n - 1], result.left[n - 1],
            spine[n - 2].x - spine[n - 1].x, spine[n - 2].y - spine[n - 1].y, includeMoveTo = false)
        // Left side: end -> start.
        addSide(ops, result.left, spine, hw, turn, sideSign = -1, forward = false)
        ops += OpClose()
        return ops
    }

    /**
     * Clamps a join point so it never lies farther than [JOIN_CLAMP_FACTOR]
     * times [r] from [vertex]. Joins are constructed at exactly [r]; the clamp
     * is a safety net, not a runtime check — it never throws.
     */
    internal fun clampJoinPoint(vertex: StrokeOutline.Pt, p: StrokeOutline.Pt, r: Float): StrokeOutline.Pt {
        val dx = p.x - vertex.x
        val dy = p.y - vertex.y
        val d = sqrt(dx * dx + dy * dy)
        val max = JOIN_CLAMP_FACTOR * r
        if (d <= max) return p
        val s = max / d
        return StrokeOutline.Pt(vertex.x + dx * s, vertex.y + dy * s)
    }

    /**
     * Emits one side of the outline. [sidePts] is the side in FORWARD spine
     * order; [forward] selects the traversal direction (the right side runs
     * start -> end, the left side runs end -> start).
     *
     * Vertex passes through a midpoint-quadratic scheme
     * (`moveTo/lineTo mid(e0,e1)`, then per internal vertex
     * `quadTo(e[i], mid(e[i],e[i+1]))`, final `lineTo e[last]`). Internal
     * vertices on the INNER side of a tight turn (> ~60 degrees, or where the
     * inner offset doubles back) emit a bounded join instead: a straight line
     * to `spine[i] + r*nIn` (the rail endpoint on the incoming normal), then a
     * single arc of radius [hw][i] centered on the spine vertex around to
     * `spine[i] + r*nOut`. Every emitted join point is within the half width
     * of the spine vertex, so the join stays inside the stroke body at any
     * turn angle, including near-reversals. The fill rule is nonzero winding
     * (Path default), so a small remaining fold inside a turn is covered by
     * the stroke body and invisible; the outer side is untouched.
     */
    private fun addSide(
        ops: MutableList<OutlineOp>,
        sidePts: List<StrokeOutline.Pt>,
        spine: Array<StrokeOutline.Pt>,
        hw: FloatArray,
        turn: FloatArray,
        sideSign: Int,
        forward: Boolean
    ) {
        val n = sidePts.size
        val idx = if (forward) (0 until n).toList() else (n - 1 downTo 0).toList()
        val e = idx.map { sidePts[it] }
        val m = e.size

        // Precompute which internal vertices get a bounded inner join, and the
        // arc parameters for each join.
        val isJoin = BooleanArray(m)
        val joinAnchor = arrayOfNulls<StrokeOutline.Pt>(m)
        val joinExit = arrayOfNulls<StrokeOutline.Pt>(m)
        val arcStartDeg = FloatArray(m)
        val arcSweepDeg = FloatArray(m)
        val arcRadius = FloatArray(m)
        for (j in 1 until m - 1) {
            val i = idx[j]
            val phi = turn[i]
            val inner = (phi > 0f) == (sideSign > 0)
            // A fold only has meaning at an actual bend; straight runs keep the quad chain.
            isJoin[j] = inner && (abs(phi) > TIGHT_TURN_RAD || (abs(phi) > FOLD_TURN_RAD && dotSide(sidePts, i) < 0f))
            if (!isJoin[j]) continue
            val tIn = unit(spine[i].x - spine[i - 1].x, spine[i].y - spine[i - 1].y)
            val tOut = unit(spine[i + 1].x - spine[i].x, spine[i + 1].y - spine[i].y)
            val sgn = if (phi >= 0f) 1f else -1f
            val nIn = StrokeOutline.Pt(-sgn * tIn.y, sgn * tIn.x)
            val nOut = StrokeOutline.Pt(-sgn * tOut.y, sgn * tOut.x)
            val r = hw[i].coerceAtLeast(EPS)
            val c = spine[i]
            val a1 = StrokeOutline.Pt(c.x + r * nIn.x, c.y + r * nIn.y)
            val a2 = StrokeOutline.Pt(c.x + r * nOut.x, c.y + r * nOut.y)
            val a1Rad = atan2(a1.y - c.y, a1.x - c.x)
            val a2Rad = atan2(a2.y - c.y, a2.x - c.x)
            var sweep = wrapPi(a2Rad - a1Rad)
            if (phi > 0f && sweep < 0f) sweep += (2.0 * Math.PI).toFloat()
            if (phi < 0f && sweep > 0f) sweep -= (2.0 * Math.PI).toFloat()
            // Safety net: no join point ever lies farther than 1.5 * r from the vertex.
            joinAnchor[j] = clampJoinPoint(c, if (forward) a1 else a2, r)
            joinExit[j] = clampJoinPoint(c, if (forward) a2 else a1, r)
            arcStartDeg[j] = if (forward) Math.toDegrees(a1Rad.toDouble()).toFloat() else Math.toDegrees(a2Rad.toDouble()).toFloat()
            arcSweepDeg[j] = if (forward) Math.toDegrees(sweep.toDouble()).toFloat() else -Math.toDegrees(sweep.toDouble()).toFloat()
            arcRadius[j] = r
        }

        ops += OpLineTo((e[0].x + e[1].x) / 2f, (e[0].y + e[1].y) / 2f)
        for (j in 1 until m - 1) {
            if (isJoin[j]) {
                val i = idx[j]
                // Bounded join: line to the incoming rail endpoint, then a single
                // arc of radius r centered on the vertex around to the outgoing
                // rail endpoint. No truncation, no swallowed vertices.
                ops += OpLineTo(joinAnchor[j]!!.x, joinAnchor[j]!!.y)
                ops += OpArc(spine[i].x, spine[i].y, arcRadius[j], arcStartDeg[j], arcSweepDeg[j])
                continue
            }
            ops += OpQuadTo(e[j].x, e[j].y, (e[j].x + e[j + 1].x) / 2f, (e[j].y + e[j + 1].y) / 2f)
        }
        ops += OpLineTo(e[m - 1].x, e[m - 1].y)
    }

    /** Dot product of the adjacent inner-edge segments at vertex [i] (fold detection). */
    private fun dotSide(sidePts: List<StrokeOutline.Pt>, i: Int): Float {
        val d1x = sidePts[i].x - sidePts[i - 1].x
        val d1y = sidePts[i].y - sidePts[i - 1].y
        val d2x = sidePts[i + 1].x - sidePts[i].x
        val d2y = sidePts[i + 1].y - sidePts[i].y
        return d1x * d2x + d1y * d2y
    }

    /**
     * Emits a round cap arc from [from] to [to] (both near the circle centered
     * at [center] with [radius]), bulging away from [awayDx]/[awayDy] (the
     * direction opposite the stroke at that end).
     */
    private fun addCap(
        ops: MutableList<OutlineOp>,
        center: StrokeOutline.Pt,
        radius: Float,
        from: StrokeOutline.Pt,
        to: StrokeOutline.Pt,
        awayDx: Float,
        awayDy: Float,
        includeMoveTo: Boolean
    ) {
        if (radius < EPS) {
            if (includeMoveTo) ops += OpMoveTo(from.x, from.y)
            ops += OpLineTo(to.x, to.y)
            return
        }
        val awayLen = hypot(awayDx, awayDy)
        val ux = if (awayLen < EPS) 0f else awayDx / awayLen
        val uy = if (awayLen < EPS) 0f else awayDy / awayLen
        val a1 = atan2(from.y - center.y, from.x - center.x)
        val midPlus = a1 + (Math.PI / 2).toFloat()
        val midMinus = a1 - (Math.PI / 2).toFloat()
        // Bulge AWAY from the stroke body: [ux],[uy] points into the stroke,
        // so pick the sweep whose mid-direction is most OPPOSITE to it.
        val dotPlus = cos(midPlus) * ux + sin(midPlus) * uy
        val dotMinus = cos(midMinus) * ux + sin(midMinus) * uy
        val sweep = if (dotPlus <= dotMinus) Math.PI else -Math.PI
        if (includeMoveTo) ops += OpMoveTo(from.x, from.y)
        ops += OpArc(
            center.x, center.y, radius,
            Math.toDegrees(a1.toDouble()).toFloat(),
            Math.toDegrees(sweep).toFloat()
        )
    }

    /** Wraps [angle] into (-PI, PI]. */
    private fun wrapPi(angle: Float): Float {
        var a = angle % (2.0 * Math.PI).toFloat()
        if (a > Math.PI) a -= (2.0 * Math.PI).toFloat()
        if (a <= -Math.PI) a += (2.0 * Math.PI).toFloat()
        return a
    }

    private fun unit(dx: Float, dy: Float): StrokeOutline.Pt {
        val len = sqrt(dx * dx + dy * dy)
        return if (len < EPS) StrokeOutline.Pt(0f, 0f) else StrokeOutline.Pt(dx / len, dy / len)
    }
}
