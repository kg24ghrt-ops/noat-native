package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [Eraser] hit-testing and gap-filling (pure Kotlin, no Android). */
public class EraserTest {

    private data class Pt(val x: Float, val y: Float)

    /** Radius matching the previous [Eraser.RADIUS_PX] used by the tests. */
    private val radius = 12f

    private fun boundsOf(points: List<Pt>, pad: Float): Eraser.Bounds {
        var minX = points[0].x
        var maxX = points[0].x
        var minY = points[0].y
        var maxY = points[0].y
        for (p in points) {
            minX = kotlin.math.min(minX, p.x)
            maxX = kotlin.math.max(maxX, p.x)
            minY = kotlin.math.min(minY, p.y)
            maxY = kotlin.math.max(maxY, p.y)
        }
        return Eraser.Bounds(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }

    @Test
    public fun touchNearVertexHits() {
        val points = listOf(Pt(0f, 0f), Pt(50f, 0f), Pt(50f, 50f))
        val bounds = boundsOf(points, 0f)
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 0f, 0f, radius))
    }

    @Test
    public fun touchNearSegmentButNotVertexHits() {
        // Segment from (0,0) to (100,0); touch at (50, 6) is within 12 px of
        // the segment but more than 12 px from either vertex.
        val points = listOf(Pt(0f, 0f), Pt(100f, 0f))
        val bounds = boundsOf(points, 0f)
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 6f, radius))
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 13f, radius))
    }

    @Test
    public fun touchFarFromStrokeMisses() {
        val points = listOf(Pt(0f, 0f), Pt(100f, 0f))
        val bounds = boundsOf(points, 0f)
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 200f, 0f, radius))
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 100f, radius))
    }

    @Test
    public fun emptyPolylineNeverHits() {
        val bounds = Eraser.Bounds(0f, 0f, 0f, 0f)
        assertFalse(Eraser.touches<Pt>(emptyList<Pt>(), { it.x }, { it.y }, bounds, 0f, 0f, radius))
    }

    @Test
    public fun boundsQuickRejectsOutsideRadius() {
        // Stroke far away but within axis-aligned extent of a single coord --
        // distance still exceeds radius.
        val points = listOf(Pt(1000f, 1000f))
        val bounds = boundsOf(points, 0f)
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 0f, 0f, radius))
    }

    @Test
    public fun touchMidwayBetweenDistantSamplesHits() {
        // Two samples 200px apart; the eraser radius (12px) alone would not
        // catch a stroke 60px from either sample, but a touch midway along
        // the segment is on the stroke path. This is the gap case that
        // intermediate path testing in InkCanvasView is meant to catch.
        val points = listOf(Pt(0f, 0f), Pt(200f, 0f))
        val bounds = boundsOf(points, 0f)
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 100f, 1f, radius))
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 100f, 11f, radius))
    }

    // --- intermediatePoints (gap-filling step generation) ---

    @Test
    public fun intermediatePointsEmptyWhenWithinStep() {
        // Distance 5 <= step 10: no intermediate points needed.
        assertEquals(emptyList<Pair<Float, Float>>(), Eraser.intermediatePoints(0f, 0f, 5f, 0f, 10f))
    }

    @Test
    public fun intermediatePointsReturnsStepsAtMostMaxStep() {
        // From (0,0) to (100,0) with step 25: points at 25,50,75 (endpoint
        // excluded; the caller tests the endpoint itself). These values are
        // exactly representable as Float.
        val points = Eraser.intermediatePoints(0f, 0f, 100f, 0f, 25f)
        assertEquals(listOf(25f to 0f, 50f to 0f, 75f to 0f), points)
    }

    @Test
    public fun intermediatePointsInterpolatesY() {
        // From (0,0) to (10,10) with step small enough for two intermediates.
        val points = Eraser.intermediatePoints(0f, 0f, 10f, 10f, 4f)
        // dist = sqrt(200) ≈ 14.14, step = 4, steps = ceil(14.14/4) = 4 -> t = 0.25, 0.5, 0.75
        assertEquals(listOf(2.5f to 2.5f, 5f to 5f, 7.5f to 7.5f), points)
    }

    @Test
    public fun intermediatePointsSamePointIsEmpty() {
        assertEquals(emptyList<Pair<Float, Float>>(), Eraser.intermediatePoints(3f, 3f, 3f, 3f, 10f))
    }

    @Test
    public fun intermediatePointsHandlesVerticalSegment() {
        val points = Eraser.intermediatePoints(0f, 0f, 0f, 30f, 10f)
        assertEquals(listOf(0f to 10f, 0f to 20f), points)
    }

    // --- eraser tolerance with stored per-point half width ---

    @Test
    public fun eraserToleranceUsesMaxHalfWidth() {
        // A stroke whose vertex is 14px from the touch: base radius 12 misses,
        // but the effective radius max(12, maxHalfWidth=14) hits.
        val points = listOf(Pt(0f, 0f))
        val bounds = Eraser.Bounds(-14f, -14f, 14f, 14f)
        val maxHalfWidth = 14f
        val effRadius = kotlin.math.max(radius, maxHalfWidth)
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 14f, 0f, radius))
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 14f, 0f, effRadius))
    }

    @Test
    public fun eraserToleranceUsesLargerOfRadiusAndHalfWidth() {
        // Touch far from the vertex (distance 20) but inside bounds: radius 12
        // alone misses; effRadius = max(12, maxHalfWidth=5) = 12 still misses.
        val points = listOf(Pt(20f, 0f))
        val bounds = Eraser.Bounds(-25f, -25f, 25f, 25f)
        val maxHalfWidth = 5f
        val effRadius = kotlin.math.max(radius, maxHalfWidth) // 12
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 20f, 20f, effRadius))
    }
}
