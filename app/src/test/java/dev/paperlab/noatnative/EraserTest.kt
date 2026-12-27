package dev.paperlab.noatnative

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [Eraser] hit-testing (pure Kotlin, no Android). */
public class EraserTest {

    private data class Pt(val x: Float, val y: Float)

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
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 0f, 0f, Eraser.RADIUS_PX))
    }

    @Test
    public fun touchNearSegmentButNotVertexHits() {
        // Segment from (0,0) to (100,0); touch at (50, 6) is within 12 px of
        // the segment but more than 12 px from either vertex.
        val points = listOf(Pt(0f, 0f), Pt(100f, 0f))
        val bounds = boundsOf(points, 0f)
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 6f, Eraser.RADIUS_PX))
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 13f, Eraser.RADIUS_PX))
    }

    @Test
    public fun touchFarFromStrokeMisses() {
        val points = listOf(Pt(0f, 0f), Pt(100f, 0f))
        val bounds = boundsOf(points, 0f)
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 200f, 0f, Eraser.RADIUS_PX))
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 50f, 100f, Eraser.RADIUS_PX))
    }

    @Test
    public fun emptyPolylineNeverHits() {
        val bounds = Eraser.Bounds(0f, 0f, 0f, 0f)
        assertFalse(Eraser.touches<Pt>(emptyList<Pt>(), { it.x }, { it.y }, bounds, 0f, 0f, Eraser.RADIUS_PX))
    }

    @Test
    public fun boundsQuickRejectsOutsideRadius() {
        // Stroke far away but within axis-aligned extent of a single coord --
        // distance still exceeds radius.
        val points = listOf(Pt(1000f, 1000f))
        val bounds = boundsOf(points, 0f)
        assertFalse(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 0f, 0f, Eraser.RADIUS_PX))
    }

    @Test
    public fun touchMidwayBetweenDistantSamplesHits() {
        // Two samples 200px apart; the eraser radius (12px) alone would not
        // catch a stroke 60px from either sample, but a touch midway along
        // the segment is on the stroke path. This is the gap case that
        // intermediate path testing in InkCanvasView is meant to catch.
        val points = listOf(Pt(0f, 0f), Pt(200f, 0f))
        val bounds = boundsOf(points, 0f)
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 100f, 1f, Eraser.RADIUS_PX))
        assertTrue(Eraser.touches<Pt>(points, { it.x }, { it.y }, bounds, 100f, 11f, Eraser.RADIUS_PX))
    }
}
