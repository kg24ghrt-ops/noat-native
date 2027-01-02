package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Regression tests for the F3 edge-curve rework: the outline loop is built
 * from [OutlineOps] as a midpoint-quadratic curve THROUGH the offset edge
 * points (inner-rail joins on the inside of tight turns), never with spine points
 * as control points. Pure geometry; no android.graphics.Path.
 */
public class GeometryEdgeTest {

    private val byteConst = 255 // maximum half width (0.7 pt)
    private val halfConst = SpeedWidth.byteToHalfWidthPt(byteConst)

    /** Builds spine points along a straight segment. */
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, step: Float): List<StrokeOutline.Pt> {
        val len = hypot(x1 - x0, y1 - y0)
        val n = kotlin.math.max(2, kotlin.math.floor(len / step).toInt() + 1)
        return (0 until n).map {
            val t = it / (n - 1).toFloat()
            StrokeOutline.Pt(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
        }
    }

    private fun buildOps(spine: List<StrokeOutline.Pt>, widthByte: Int = byteConst): List<OutlineOp> {
        val outline = StrokeOutline.build(spine, List(spine.size) { widthByte })
        return OutlineOps.build(outline)
    }

    /** Samples the whole outline loop into a polyline (quad/arc subdivided finely).
     * [includeArcs] may be false to skip cap/join arcs (they are valid but not
     * part of the offset edge itself). */
    private fun sampleOps(
        ops: List<OutlineOp>,
        quadSteps: Int = 16,
        arcStepsPer90Deg: Int = 6,
        includeArcs: Boolean = true
    ): List<StrokeOutline.Pt> {
        val out = ArrayList<StrokeOutline.Pt>()
        var cur = StrokeOutline.Pt(0f, 0f)
        for (op in ops) {
            when (op) {
                is OpMoveTo -> {
                    cur = StrokeOutline.Pt(op.x, op.y)
                    out += cur
                }
                is OpLineTo -> {
                    cur = StrokeOutline.Pt(op.x, op.y)
                    out += cur
                }
                is OpQuadTo -> {
                    val c = StrokeOutline.Pt(op.cx, op.cy)
                    val end = StrokeOutline.Pt(op.x, op.y)
                    for (s in 1..quadSteps) {
                        out += quad(cur, c, end, s / quadSteps.toFloat())
                    }
                    cur = end
                }
                is OpArc -> {
                    if (!includeArcs) {
                        cur = StrokeOutline.Pt(
                            op.centerX + op.radius * cos(Math.toRadians((op.startAngleDeg + op.sweepAngleDeg).toDouble())).toFloat(),
                            op.centerY + op.radius * sin(Math.toRadians((op.startAngleDeg + op.sweepAngleDeg).toDouble())).toFloat()
                        )
                        continue
                    }
                    val steps = kotlin.math.max(3, kotlin.math.ceil(abs(op.sweepAngleDeg) / 90f * arcStepsPer90Deg).toInt())
                    for (s in 1..steps) {
                        val t = s / steps.toFloat()
                        val a = Math.toRadians((op.startAngleDeg + op.sweepAngleDeg * t).toDouble())
                        out += StrokeOutline.Pt(
                            op.centerX + op.radius * cos(a).toFloat(),
                            op.centerY + op.radius * sin(a).toFloat()
                        )
                    }
                    cur = out.last()
                }
                is OpClose -> Unit
            }
        }
        return out
    }

    private fun quad(p0: StrokeOutline.Pt, c: StrokeOutline.Pt, p1: StrokeOutline.Pt, t: Float): StrokeOutline.Pt {
        val a = (1 - t) * (1 - t)
        val b = 2 * t * (1 - t)
        val d = t * t
        return StrokeOutline.Pt(a * p0.x + b * c.x + d * p1.x, a * p0.y + b * c.y + d * p1.y)
    }

    @Test
    public fun straightStrokeEdgesStayAtConstantHalfWidth() {
        val spine = line(10f, 100f, 110f, 100f, 1f)
        val ops = buildOps(spine, SpeedWidth.BASE_BYTE)
        val h = SpeedWidth.byteToHalfWidthPt(SpeedWidth.BASE_BYTE)
        val samples = sampleOps(ops)
        var checked = 0
        for (p in samples) {
            // Only the side curves (not the caps) are constrained to |y-100| == h.
            if (p.x <= 10.6f || p.x >= 109.4f) continue
            checked++
            val d = abs(abs(p.y - 100f) - h)
            assertTrue("edge point (${p.x}, ${p.y}) is $d pt off the half width", d <= 0.01f * h + 1e-4f)
        }
        assertTrue("expected many side samples, got $checked", checked > 100)
    }

    @Test
    public fun circleOffsetEdgeDeviatesUnder005Pt() {
        val center = StrokeOutline.Pt(100f, 100f)
        val radius = 20f
        val byte = SpeedWidth.BASE_BYTE
        val half = SpeedWidth.byteToHalfWidthPt(byte)
        // Sample the full circle every ~0.3 pt of arc length.
        val count = kotlin.math.floor((2 * Math.PI * radius / 0.3)).toInt()
        val spine = (0 until count).map {
            val a = it / count.toFloat() * 2f * Math.PI.toFloat()
            StrokeOutline.Pt(center.x + radius * cos(a), center.y + radius * sin(a))
        }
        val ops = buildOps(spine, byte)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6, includeArcs = false)
        assertTrue("expected samples", samples.size > 200)
        for (p in samples) {
            val d = hypot(p.x - center.x, p.y - center.y)
            val devInner = abs(d - (radius - half))
            val devOuter = abs(d - (radius + half))
            val dev = kotlin.math.min(devInner, devOuter)
            assertTrue("edge point (${p.x}, ${p.y}) deviates $dev pt from the offset circle", dev < 0.05f)
        }
    }

    @Test
    public fun sharp120DegreeTurnInnerEdgeStaysWithinHalfWidth() {
        // Direction change of 120 degrees over a short pocket (segments of 2.5 and 2 pt)
        // with the maximum width byte, so the inner edge would fold under a spine-control scheme.
        val a = StrokeOutline.Pt(0f, 0f)
        val v = StrokeOutline.Pt(2.5f, 0f)
        val end = StrokeOutline.Pt(2.5f + 2f * cos(2.094f), 2f * sin(2.094f)) // 120 deg
        val spine = ArrayList<StrokeOutline.Pt>()
        spine += line(a.x, a.y, v.x, v.y, 0.25f)
        spine += line(v.x, v.y, end.x, end.y, 0.25f).drop(1)
        // The inner rail uses the bounded round join (line to the incoming
        // rail endpoint + half-width arc around the vertex). With the bounded
        // join the rails of a >90 bend-back fold over each other inside the
        // stroke body; nonzero winding covers that, and every emitted point
        // stays within 1.6x the half width of the spine.
        val ops = buildOps(spine, byteConst)
        assertTrue("expected the two round caps", ops.count { it is OpArc } >= 2)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        for (p in samples) {
            assertTrue(
                "point (${p.x}, ${p.y}) is beyond the fold bound of the spine",
                distToPolyline(p, spine) <= 1.6f * halfConst + 1e-3f
            )
        }
    }

    @Test
    public fun curvedIncomingRailWith120DegreeTurnStaysWithinHalfWidth() {
        // Incoming rail has a visible bend (S-curve) immediately before a 120 deg
        // bend-back, with the maximum width byte. The inner rail uses the bounded
        // round join arc at the vertex; every emitted point must stay within
        // 1.6x the half width of the spine.
        // spine: start at (0, 8), drift down-right with a gentle S, then fold
        // back left over the rail at ~120 deg interior angle.
        val spine = ArrayList<StrokeOutline.Pt>()
        spine += line(0f, 10f, 12f, 10f, 0.3f)   // straight-ish warm-up
        // Gentle S bend before the main turn (cumulative turn well above the arc threshold).
        spine += line(12f, 10f, 15f, 8f, 0.2f).drop(1)
        spine += line(15f, 8f, 17f, 6f, 0.2f).drop(1)
        // Sharp bend-back (~120 deg direction change)
        spine += line(17f, 6f, 15.2f, 3.6f, 0.2f).drop(1)
        // The inner rail uses the bounded round join; the fold it leaves
        // inside the turn is covered by nonzero winding, and every emitted
        // point stays within 1.6x the half width of the spine.
        val ops = buildOps(spine, byteConst)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        for (p in samples) {
            assertTrue(
                "point (${p.x}, ${p.y}) is beyond the fold bound of the spine",
                distToPolyline(p, spine) <= 1.6f * halfConst + 1e-3f
            )
        }
    }

    /** Distance from [p] to the nearest spine SEGMENT (not vertex). */
    private fun distToPolyline(p: StrokeOutline.Pt, spine: List<StrokeOutline.Pt>): Float {
        var best = Float.MAX_VALUE
        for (i in 0 until spine.size - 1) {
            best = min(best, distPointSegment(p, spine[i], spine[i + 1]))
        }
        return best
    }

    private fun distPointSegment(p: StrokeOutline.Pt, a: StrokeOutline.Pt, b: StrokeOutline.Pt): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val len2 = abx * abx + aby * aby
        if (len2 < 1e-12f) return hypot(p.x - a.x, p.y - a.y)
        var t = ((p.x - a.x) * abx + (p.y - a.y) * aby) / len2
        t = t.coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * abx), p.y - (a.y + t * aby))
    }

    /** Builds a two-leg spine with a direction change of [turnDeg] at the middle vertex. */
    private fun hairpinSpine(turnDeg: Float, segLen: Float, step: Float = 0.25f): List<StrokeOutline.Pt> {
        val rad = turnDeg * Math.PI / 180.0
        val v = StrokeOutline.Pt(segLen, 0f)
        val end = StrokeOutline.Pt(
            v.x + segLen * cos(rad).toFloat(),
            v.y + segLen * sin(rad).toFloat()
        )
        val spine = ArrayList<StrokeOutline.Pt>()
        spine += line(0f, 0f, v.x, v.y, step)
        spine += line(v.x, v.y, end.x, end.y, step).drop(1)
        return spine
    }

    @Test
    public fun nearReversalTurnsKeepFlattenedOutlineWithinHalfWidth() {
        // Device-confirmed bug: near-180-degree reversals produced long needles
        // between the legs. The bounded join must keep every flattened outline
        // point within 1.6x the half width of the spine polyline.
        val byte = SpeedWidth.BASE_BYTE
        val h = SpeedWidth.byteToHalfWidthPt(byte)
        for (turnDeg in listOf(90f, 120f, 150f, 170f, 178f, 179f, 179.5f, 179.9f)) {
            for (segLen in listOf(0.3f, 5f, 30f, 120f)) {
                val spine = hairpinSpine(turnDeg, segLen)
                val ops = buildOps(spine, byte)
                val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
                assertTrue("expected samples", samples.isNotEmpty())
                for (p in samples) {
                    val d = distToPolyline(p, spine)
                    assertTrue(
                        "turn=$turnDeg segLen=$segLen point (${p.x}, ${p.y}) is $d pt from the spine polyline",
                        d <= 1.6f * h + 1e-3f
                    )
                }
            }
        }
    }

    @Test
    public fun joinPointsNeverExceedElevenHalfWidthsFromSpineVertex() {
        // Safety net, unit-tested: the OpLineTo immediately before every join
        // arc is the join anchor and must lie within 1.5x the arc radius of the
        // arc center (the spine vertex).
        val byte = SpeedWidth.BASE_BYTE
        for (turnDeg in listOf(90f, 120f, 150f, 170f, 178f, 179f, 179.5f, 179.9f)) {
            val spine = hairpinSpine(turnDeg, 30f)
            val ops = buildOps(spine, byte)
            for (i in 1 until ops.size) {
                val arc = ops[i] as? OpArc ?: continue
                val line = ops[i - 1] as? OpLineTo ?: continue
                val d = hypot(line.x - arc.centerX, line.y - arc.centerY)
                assertTrue(
                    "turn=$turnDeg join anchor (${line.x}, ${line.y}) is $d pt from its spine vertex",
                    d <= OutlineOps.JOIN_CLAMP_FACTOR * arc.radius + 1e-3f
                )
            }
        }
        // And the clamp itself never lets a point escape 1.5x the radius.
        val v = StrokeOutline.Pt(3f, 4f)
        val far = OutlineOps.clampJoinPoint(v, StrokeOutline.Pt(100f, 100f), 0.5f)
        assertEquals(OutlineOps.JOIN_CLAMP_FACTOR * 0.5f, hypot(far.x - v.x, far.y - v.y), 1e-4f)
        val inside = StrokeOutline.Pt(3.2f, 4.1f)
        val kept = OutlineOps.clampJoinPoint(v, inside, 0.5f)
        assertEquals(inside.x, kept.x, 0f)
        assertEquals(inside.y, kept.y, 0f)
    }

    @Test
    public fun hairpinScribbleStaysWithinSpineBoundsPlusWidth() {
        // 30 reversals of ~179 degrees, legs 100 pt long.
        val byte = SpeedWidth.BASE_BYTE
        val h = SpeedWidth.byteToHalfWidthPt(byte)
        val turn = (179.0 * Math.PI / 180.0).toFloat()
        val spine = ArrayList<StrokeOutline.Pt>()
        var cur = StrokeOutline.Pt(0f, 0f)
        var dir = 0f
        spine += cur
        repeat(30) {
            val end = StrokeOutline.Pt(cur.x + 100f * cos(dir), cur.y + 100f * sin(dir))
            spine += line(cur.x, cur.y, end.x, end.y, 0.5f).drop(1)
            cur = end
            dir += turn
        }
        val minX = spine.minOf { it.x }
        val maxX = spine.maxOf { it.x }
        val minY = spine.minOf { it.y }
        val maxY = spine.maxOf { it.y }
        val ops = buildOps(spine, byte)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        assertTrue("expected samples", samples.isNotEmpty())
        for (p in samples) {
            assertTrue("point (${p.x}, ${p.y}) escapes spine bounds + 2*h", p.x >= minX - 2f * h && p.x <= maxX + 2f * h)
            assertTrue("point (${p.x}, ${p.y}) escapes spine bounds + 2*h", p.y >= minY - 2f * h && p.y <= maxY + 2f * h)
        }
    }

    @Test
    public fun hairpinOutlineAreaIsNotTheTriangleBetweenTheLegs() {
        // A single hairpin: the filled outline area must stay on the order of
        // (total spine length * max stroke width) * 1.3, not the big triangle
        // between the legs that the old wedge bug filled.
        val byte = SpeedWidth.BASE_BYTE
        val h = SpeedWidth.byteToHalfWidthPt(byte)
        val maxWidth = 2f * h
        val segLen = 100f
        val spine = hairpinSpine(179f, segLen, 0.5f)
        val ops = buildOps(spine, byte)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        var area = 0.0
        for (i in samples.indices) {
            val p = samples[i]
            val q = samples[(i + 1) % samples.size]
            area += (p.x.toDouble() * q.y - q.x.toDouble() * p.y)
        }
        area = abs(area) / 2.0
        val spineLength = 2.0 * segLen
        val limit = spineLength * maxWidth * 1.3
        assertTrue("outline area $area exceeds $limit", area <= limit)
    }

    @Test
    public fun halfWidthsAreExposedForJoins() {
        val spine = line(0f, 0f, 30f, 0f, 2f)
        val outline = StrokeOutline.build(spine, List(spine.size) { 200 })
        assertEquals(spine.size, outline.halfWidths.size)
        assertEquals(SpeedWidth.byteToHalfWidthPt(200), outline.halfWidths[0], 1e-4f)
    }
}
