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
 * offset would fold over itself) clip or round the inner edge: when the
 * incoming rail is straight, the inner rail ends at the equidistant cusp of
 * the two offset lines (a cusp, the exact capsule-union boundary); when the
 * inner rail is curved, a round join (an arc of the half-width radius
 * centered on the spine vertex) is used instead of the cusp.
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

    /** Maximum cumulative turn allowed along the incoming rail for the cusp to be used. */
    private const val MAX_RAIL_TURN_RAD: Float = (5.0 * Math.PI / 180.0).toFloat()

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
     * Emits one side of the outline. [sidePts] is the side in FORWARD spine
     * order; [forward] selects the traversal direction (the right side runs
     * start -> end, the left side runs end -> start).
     *
     * Vertex passes through a midpoint-quadratic scheme
     * (`moveTo/lineTo mid(e0,e1)`, then per internal vertex
     * `quadTo(e[i], mid(e[i],e[i+1]))`, final `lineTo e[last]`). Internal
     * vertices on the INNER side of a tight turn (> ~60 degrees, or where the
     * inner offset doubles back) clip or round the inner edge: when the rail from the
     * previous vertex to this one is straight, the inner rail ends at the equidistant
     * cusp of the two offset lines (the exact capsule-union boundary) and the outgoing
     * rail continues from there — so the inner edge never folds or self-intersects,
     * even for bend-backs. When the inner rail is curved (a bend right before the
     * tight vertex), the spine-control round join (arc of half-width radius centered
     * on the vertex) is used instead of the cusp; a near-reversal (~180 degrees)
     * curved-rail join is a known limitation and may still self-intersect.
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

        // Precompute which internal vertices clip or round the inner rail (inner
        // side of a tight turn or a folding inner offset), and for each join the
        // anchor the incoming quad ends at: the equidistant cusp of the two offset
        // lines when the incoming rail is straight, the arc start of a round join
        // when the rail is curved.
        val isJoin = BooleanArray(m)
        val useArc = BooleanArray(m)
        val joinAnchor = arrayOfNulls<StrokeOutline.Pt>(m)
        val arcEndPt = arrayOfNulls<StrokeOutline.Pt>(m)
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
            // Solve s*tIn - u*tOut = r*(nOut - nIn); degenerate (parallel) rails keep the quad chain.
            val rhx = r * (nOut.x - nIn.x)
            val rhy = r * (nOut.y - nIn.y)
            val det = tIn.y * tOut.x - tIn.x * tOut.y
            if (abs(det) < 1e-4f) {
                isJoin[j] = false
                continue
            }
            val s = (rhx * (-tOut.y) - rhy * (-tOut.x)) / det
            // Cusp recession along -tIn; used to size the backward scan for curvature.
            val recession = -s
            // Curved incoming rail? Scan back over the recession window tracking
            // the cumulative turn; a bend there means the cusp would cut true
            // geometry, so use the arc round join instead.
            var back = 0f
            var curved = false
            var k = j - 1
            while (k >= 1 && back < recession) {
                val dx = spine[idx[k]].x - spine[idx[k + 1]].x
                val dy = spine[idx[k]].y - spine[idx[k + 1]].y
                back += kotlin.math.sqrt(dx * dx + dy * dy)
                if (abs(turn[idx[k]]) > MAX_RAIL_TURN_RAD) {
                    curved = true
                    break
                }
                k--
            }
            useArc[j] = curved
            if (curved) {
                // Round join: arc of radius r centered on the spine vertex.
                val c = spine[i]
                val aStart = StrokeOutline.Pt(c.x + r * nIn.x, c.y + r * nIn.y)
                val aEnd = StrokeOutline.Pt(c.x + r * nOut.x, c.y + r * nOut.y)
                val a1 = atan2(aStart.y - c.y, aStart.x - c.x)
                val a2 = atan2(aEnd.y - c.y, aEnd.x - c.x)
                var sweep = wrapPi(a2 - a1)
                if (phi > 0f && sweep < 0f) sweep += (2.0 * Math.PI).toFloat()
                if (phi < 0f && sweep > 0f) sweep -= (2.0 * Math.PI).toFloat()
                arcStartDeg[j] = if (forward) Math.toDegrees(a1.toDouble()).toFloat() else Math.toDegrees(a2.toDouble()).toFloat()
                arcSweepDeg[j] = if (forward) Math.toDegrees(sweep.toDouble()).toFloat() else -Math.toDegrees(sweep.toDouble()).toFloat()
                arcRadius[j] = r
                joinAnchor[j] = if (forward) aStart else aEnd
                arcEndPt[j] = if (forward) aEnd else aStart
            } else {
                // Cusp: the rail ends at the equidistant point of the two offset lines.
                joinAnchor[j] = StrokeOutline.Pt(spine[i].x + s * tIn.x + r * nIn.x, spine[i].y + s * tIn.y + r * nIn.y)
            }
        }

        // Vertices the cusp swallows: after a cusp join at j, the offset points
        // of the following vertices up to the equidistant point all lie inside
        // the body of the outgoing segment (the chain was truncated back to
        // P), so they emit nothing and the chain resumes after P. Arc joins
        // keep the outgoing rail intact (no swallow).
        val skip = BooleanArray(m)
        for (j in 1 until m - 1) {
            if (!isJoin[j] || useArc[j]) continue
            val i = idx[j]
            val tOut = unit(spine[i + 1].x - spine[i].x, spine[i + 1].y - spine[i].y)
            val pt = joinAnchor[j]!!
            for (k in j + 1 until m) {
                val dx = e[k].x - pt.x
                val dy = e[k].y - pt.y
                if (dx * tOut.x + dy * tOut.y < 0f) skip[k] = true else break
            }
        }

        ops += OpLineTo((e[0].x + e[1].x) / 2f, (e[0].y + e[1].y) / 2f)
        for (j in 1 until m - 1) {
            val i = idx[j]
            if (skip[j]) continue // swallowed by the cusp; chain resumes after P
            if (isJoin[j]) {
                if (useArc[j]) {
                    // Round join: line to the arc's start, then the arc.
                    val anchor = joinAnchor[j]!!
                    ops += OpLineTo(anchor.x, anchor.y)
                    ops += OpArc(spine[i].x, spine[i].y, arcRadius[j], arcStartDeg[j], arcSweepDeg[j])
                    val exit = arcEndPt[j]!!
                    if (j < m - 2) {
                        ops += OpLineTo((exit.x + e[j + 1].x) / 2f, (exit.y + e[j + 1].y) / 2f)
                    } else {
                        ops += OpLineTo(exit.x, exit.y)
                    }
                    continue
                }
                val pt = joinAnchor[j]!!
                // The inner rail must end at the equidistant point: everything
                // emitted so far on this rail past P lies inside the body of the
                // outgoing segment and must be discarded.
                val tIn = unit(spine[i].x - spine[i - 1].x, spine[i].y - spine[i - 1].y)
                while (ops.isNotEmpty()) {
                    val lastEnd = endOf(ops.last()) ?: break
                    if ((lastEnd.x - pt.x) * tIn.x + (lastEnd.y - pt.y) * tIn.y >= 0f) {
                        ops.removeAt(ops.size - 1)
                    } else break
                }
                ops += OpLineTo(pt.x, pt.y)
                continue
            }
            // The quad leaving this vertex ends at the next join's anchor
            // (lookahead), so the chain stays on the inner rail.
            val nextJoin = j + 1 < m && isJoin[j + 1]
            val end = if (nextJoin) {
                joinAnchor[j + 1]!!
            } else {
                StrokeOutline.Pt((e[j].x + e[j + 1].x) / 2f, (e[j].y + e[j + 1].y) / 2f)
            }
            ops += OpQuadTo(e[j].x, e[j].y, end.x, end.y)
        }
        ops += OpLineTo(e[m - 1].x, e[m - 1].y)
    }

    /** Endpoint of an op for the truncation logic; null for arcs (none occur inside a side). */
    private fun endOf(op: OutlineOp): StrokeOutline.Pt? = when (op) {
        is OpMoveTo -> StrokeOutline.Pt(op.x, op.y)
        is OpLineTo -> StrokeOutline.Pt(op.x, op.y)
        is OpQuadTo -> StrokeOutline.Pt(op.x, op.y)
        else -> null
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
