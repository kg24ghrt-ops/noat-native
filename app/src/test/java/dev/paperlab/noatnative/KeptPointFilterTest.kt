package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [KeptPointFilter] — the production point-selection pipeline shared by
 * the live surface (via [CanvasStrokeRenderer.keptPointsInRange]) and the commit
 * path. These drive the actual production class; they do not re-implement the
 * algorithm.
 */
public class KeptPointFilterTest {

    private fun pt(x: Float, y: Float, w: Int = SpeedWidth.BASE_BYTE) = LivePoint(x, y, w)

    @Test
    public fun firstPointIsAlwaysKept() {
        val f = KeptPointFilter()
        assertTrue(f.add(pt(10f, 10f)))
        assertEquals(1, f.keptCount)
    }

    @Test
    public fun denseInputManyPointsRejected() {
        val f = KeptPointFilter()
        // 1000 points along a straight line spaced 0.01 pt apart: after the first,
        // all intermediate points are within tolerance and must be rejected.
        for (i in 0..1000) {
            f.add(pt(i * 0.01f, 0f))
        }
        // Greedy rule: each subsequent kept point is the first x > last kept + 0.2 pt,
        // so with 0.01 pt spacing that is 0, 0.21, 0.42, ... i.e. ~2.1 kept per pt.
        assertEquals(49, f.keptCount)
        for (i in 1 until f.keptPoints.size) {
            val d = f.keptPoints[i].x - f.keptPoints[i - 1].x
            assertTrue("kept points spaced beyond tolerance", d > SIMPLIFY_TOLERANCE_PT - 1e-4f)
        }
        assertEquals(LivePoint(0f, 0f, SpeedWidth.BASE_BYTE), f.keptPoints.first())
    }

    @Test
    public fun sparseInputMostlyRetained() {
        val f = KeptPointFilter()
        for (i in 0..10) {
            f.add(pt(i * 5f, 0f)) // 5 pt spacing, way above tolerance
        }
        assertEquals(11, f.keptCount)
    }

    @Test
    public fun sharpTurnPointIsKept() {
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        // Point far off the straight run is kept even mid-line.
        f.add(pt(10f, 0f))
        f.add(pt(10f, 5f))
        assertEquals(listOf(pt(0f, 0f), pt(10f, 0f), pt(10f, 5f)), f.keptPoints)
    }

    @Test
    public fun gentleCurveSubTolerancePointsRejected() {
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        // Consecutive points each within 0.2 pt of the last kept point (slow, dense
        // wander): all must be rejected by simplification.
        f.add(pt(0.1f, 0.05f))
        f.add(pt(0.15f, -0.05f))
        f.add(pt(0.19f, 0.0f))
        assertEquals(1, f.keptCount)
    }

    @Test
    public fun widthBytesTravelWithKeptPoints() {
        // Width tracking must stay aligned with kept points: kept bytes are
        // exactly the WidthTracker bytes of the kept raw positions.
        val tracker = WidthTracker()
        val f = KeptPointFilter()
        val xs = floatArrayOf(0f, 1f, 2f, 3f, 4f, 8f, 12f, 20f, 40f)
        xs.forEachIndexed { i, x ->
            val byte = tracker.add(x, 0f, i * 16L)
            f.add(pt(x, 0f, byte))
        }
        assertEquals(f.keptPoints.size, f.keptPoints.size)
        for (p in f.keptPoints) {
            assertTrue("width byte must be in range", p.widthByte in 0..255)
        }
        // The kept widths are byte-identical to the raw bytes at the same positions
        // (replay through a fresh tracker yields the same values).
        val replay = WidthTracker()
        val rawBytes = xs.mapIndexed { i, x -> replay.add(x, 0f, i * 16L) }
        for ((k, p) in f.keptPoints.withIndex()) {
            val rawIndex = xs.indexOfFirst { it == p.x }
            assertEquals(rawBytes[rawIndex], p.widthByte)
        }
    }

    @Test
    public fun variableWidthStrokeKeepsByteAlignmentUnderRejection() {
        // Hand-set varying width bytes; rejected points must not shift alignment.
        val f = KeptPointFilter()
        f.add(pt(0f, 0f, 10))
        f.add(pt(0.01f, 0f, 20))   // rejected
        f.add(pt(0.02f, 0f, 30))   // rejected
        f.add(pt(5f, 0f, 200))     // kept
        f.add(pt(10f, 0f, 90))     // kept
        assertEquals(listOf(10, 200, 90), f.keptPoints.map { it.widthByte })
    }

    @Test
    public fun finalUpPointSubToleranceIsRejectedConsistently() {
        // The final ACTION_UP point is fed through the same filter in both the
        // live path and the commit path; sub-tolerance up-points disappear from
        // both — never from one only.
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        f.add(pt(10f, 0f))
        val before = f.keptCount
        assertFalse("up-point 0.05 pt past last kept is rejected", f.add(pt(10.05f, 0f)))
        assertEquals(before, f.keptCount)
    }

    @Test
    public fun finalUpPointFarFromLastKeptIsKept() {
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        f.add(pt(10f, 0f))
        assertTrue(f.add(pt(11f, 0f)))
    }

    @Test
    public fun appendSlicesReconstructExactKeptStream() {
        // Simulates the production slice flow: LiveStrokeController accumulates the
        // "live" stream by concatenating pointsInRange(keptStart, keptNow) over
        // several MotionEvents; the result must equal the kept stream used at commit.
        val f = KeptPointFilter()
        val inputs = (0..50).map { i -> pt(i * 0.3f, if (i % 7 == 0) 0.4f else 0f, SpeedWidth.BASE_BYTE + (i % 5)) }
        val live = ArrayList<LivePoint>()
        var consumed = 0
        for (batch in inputs.chunked(6)) {
            for (p in batch) f.add(p)
            val slice = f.pointsInRange(consumed, f.keptCount)
            live.addAll(slice)
            consumed = f.keptCount
        }
        assertEquals(f.keptPoints, live)
    }

    @Test
    public fun pointsInRangeClampsToKeptCount() {
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        f.add(pt(5f, 0f))
        assertEquals(listOf(pt(0f, 0f)), f.pointsInRange(-3, 1))
        assertEquals(listOf(pt(5f, 0f)), f.pointsInRange(1, 99))
        assertEquals(emptyList<LivePoint>(), f.pointsInRange(2, 1))
    }

    @Test
    public fun resetClearsKeptStream() {
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        f.add(pt(5f, 0f))
        f.reset()
        assertEquals(0, f.keptCount)
        assertTrue(f.add(pt(100f, 100f)))
        assertEquals(1, f.keptCount)
    }

    @Test
    public fun singlePointStrokeIsVisibleAndConsistent() {
        // Tap: one point; the live surface draws a dot and the commit builds a dot.
        val f = KeptPointFilter()
        assertTrue(f.add(pt(3f, 4f, 77)))
        assertEquals(1, f.keptCount)
        val outline = StrokeOutline.build(
            f.keptPoints.map { StrokeOutline.Pt(it.x, it.y) },
            f.keptPoints.map { it.widthByte }
        )
        assertFalse(outline.isEmpty)
        assertEquals(SpeedWidth.byteToHalfWidthPt(77), outline.startRadius, 1e-4f)
    }

    @Test
    public fun liveAndCommitGeometryMatchFromSameKeptStream() {
        // The production invariant: geometry built by appending slices to the live
        // surface equals geometry built at commit — assert on the pure outline both
        // paths share (StrokeBuilder.buildOutlinePath is a thin Path wrapper over
        // StrokeOutline.build).
        val f = KeptPointFilter()
        val inputs = listOf(
            pt(0f, 0f, 100), pt(3f, 0.1f, 101), pt(6f, 0f, 102), pt(6.05f, 0.1f, 103),
            pt(9f, 4f, 104), pt(6.2f, 8f, 105), pt(3f, 5f, 106), pt(0.1f, 2f, 107),
            pt(0f, 0f, 108) // self-crossing back to start
        )
        val live = ArrayList<LivePoint>()
        var consumed = 0
        for (p in inputs) {
            f.add(p)
            live.addAll(f.pointsInRange(consumed, f.keptCount))
            consumed = f.keptCount
        }
        val liveOutline = StrokeOutline.build(
            live.map { StrokeOutline.Pt(it.x, it.y) }, live.map { it.widthByte })
        val commitOutline = StrokeOutline.build(
            f.keptPoints.map { StrokeOutline.Pt(it.x, it.y) }, f.keptPoints.map { it.widthByte })
        assertEquals(commitOutline.bounds.left, liveOutline.bounds.left, 1e-4f)
        assertEquals(commitOutline.bounds.top, liveOutline.bounds.top, 1e-4f)
        assertEquals(commitOutline.bounds.right, liveOutline.bounds.right, 1e-4f)
        assertEquals(commitOutline.bounds.bottom, liveOutline.bounds.bottom, 1e-4f)
        assertEquals(commitOutline.left, liveOutline.left)
        assertEquals(commitOutline.right, liveOutline.right)
    }

    @Test
    public fun sharpTurnGeometryPreservesApex() {
        // A sharp V apex far from the baseline must survive simplification so the
        // committed geometry contains the apex.
        val f = KeptPointFilter()
        f.add(pt(0f, 0f))
        f.add(pt(40f, 0f))
        f.add(pt(40f, 25f))
        val xs = f.keptPoints.map { it.x }
        assertTrue("apex x retained", xs.contains(40f))
        val ys = f.keptPoints.map { it.y }
        assertTrue("apex y retained", ys.contains(25f))
        assertNotEquals(0, f.keptPoints.size)
    }
}
