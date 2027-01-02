package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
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
    public fun sharp120DegreeTurnInnerEdgeDoesNotSelfIntersect() {
        // Direction change of 120 degrees over a short pocket (segments of 2.5 and 2 pt)
        // with the maximum width byte, so the inner edge would fold under a spine-control scheme.
        val a = StrokeOutline.Pt(0f, 0f)
        val v = StrokeOutline.Pt(2.5f, 0f)
        val end = StrokeOutline.Pt(2.5f + 2f * cos(2.094f), 2f * sin(2.094f)) // 120 deg
        val spine = ArrayList<StrokeOutline.Pt>()
        spine += line(a.x, a.y, v.x, v.y, 0.25f)
        spine += line(v.x, v.y, end.x, end.y, 0.25f).drop(1)
        // The inner edge must be clipped at the equidistant cusp (no folded
        // offset point survives), and the loop keeps its round caps (2 arcs).
        val ops = buildOps(spine, byteConst)
        assertTrue("expected the two round caps", ops.count { it is OpArc } >= 2)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        assertNoProperSelfIntersection(samples)
    }

    /** Orientation-based segment intersection; adjacent segments are skipped. */
    private fun assertNoProperSelfIntersection(p: List<StrokeOutline.Pt>) {
        fun orient(a: StrokeOutline.Pt, b: StrokeOutline.Pt, c: StrokeOutline.Pt): Float =
            (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

        fun properlyIntersects(a: StrokeOutline.Pt, b: StrokeOutline.Pt, c: StrokeOutline.Pt, d: StrokeOutline.Pt): Boolean {
            val o1 = orient(a, b, c)
            val o2 = orient(a, b, d)
            val o3 = orient(c, d, a)
            val o4 = orient(c, d, b)
            return (o1 > 0f) != (o2 > 0f) && (o3 > 0f) != (o4 > 0f)
        }

        for (i in 0 until p.size - 1) {
            for (j in i + 2 until p.size - 1) {
                if (properlyIntersects(p[i], p[i + 1], p[j], p[j + 1])) {
                    throw AssertionError(
                        "outline self-intersects between segments $i (${p[i].x},${p[i].y})-(${p[i + 1].x},${p[i + 1].y}) and $j (${p[j].x},${p[j].y})-(${p[j + 1].x},${p[j + 1].y})"
                    )
                }
            }
        }
    }

    @Test
    public fun curvedIncomingRailWith120DegreeTurnDoesNotSelfIntersect() {
        // Incoming rail has a visible bend (S-curve) immediately before a 120 deg
        // bend-back, with the maximum width byte. The inner rail must use the
        // round join arc instead of the cusp, and the loop must stay simple.
        // spine: start at (0, 8), drift down-right with a gentle S, then fold
        // back left over the rail at ~120 deg interior angle.
        val spine = ArrayList<StrokeOutline.Pt>()
        spine += line(0f, 10f, 12f, 10f, 0.3f)   // straight-ish warm-up
        // Gentle S bend before the main turn (cumulative turn well above the arc threshold).
        spine += line(12f, 10f, 15f, 8f, 0.2f).drop(1)
        spine += line(15f, 8f, 17f, 6f, 0.2f).drop(1)
        // Sharp bend-back (~120 deg direction change)
        spine += line(17f, 6f, 15.2f, 3.6f, 0.2f).drop(1)
        val ops = buildOps(spine, byteConst)
        val samples = sampleOps(ops, quadSteps = 8, arcStepsPer90Deg = 6)
        assertNoProperSelfIntersection(samples)
    }

    @Test
    public fun halfWidthsAreExposedForJoins() {
        val spine = line(0f, 0f, 30f, 0f, 2f)
        val outline = StrokeOutline.build(spine, List(spine.size) { 200 })
        assertEquals(spine.size, outline.halfWidths.size)
        assertEquals(SpeedWidth.byteToHalfWidthPt(200), outline.halfWidths[0], 1e-4f)
    }
}
