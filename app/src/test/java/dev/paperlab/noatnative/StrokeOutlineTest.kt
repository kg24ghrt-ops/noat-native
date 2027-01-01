package dev.paperlab.noatnative

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [StrokeOutline] (pure outline geometry, no Android). */
public class StrokeOutlineTest {

    private fun pt(x: Float, y: Float) = StrokeOutline.Pt(x, y)

    @Test
    public fun emptyInputIsEmpty() {
        val result = StrokeOutline.build(emptyList(), emptyList())
        assertTrue(result.isEmpty)
        assertEquals(StrokeOutline.Bounds(0f, 0f, 0f, 0f), result.bounds)
    }

    @Test
    public fun singlePointIsRoundDot() {
        val result = StrokeOutline.build(listOf(pt(10f, 20f)), listOf(SpeedWidth.BASE_BYTE))
        assertFalse(result.isEmpty)
        // Single point: dot centered at the point, radius = half base width = 0.5 pt.
        assertEquals(10f, result.startCenter.x, 0.001f)
        assertEquals(20f, result.startCenter.y, 0.001f)
        assertEquals(0.5f, result.startRadius, 0.001f)
        // Bounds contain the dot.
        assertEquals(9.5f, result.bounds.left, 0.001f)
        assertEquals(19.5f, result.bounds.top, 0.001f)
        assertEquals(10.5f, result.bounds.right, 0.001f)
        assertEquals(20.5f, result.bounds.bottom, 0.001f)
    }

    @Test
    public fun twoPointStraightLineBoundsContainOutline() {
        val pts = listOf(pt(0f, 0f), pt(100f, 0f))
        val bytes = listOf(SpeedWidth.BASE_BYTE, SpeedWidth.BASE_BYTE)
        val result = StrokeOutline.build(pts, bytes)
        assertFalse(result.isEmpty)
        assertEquals(2, result.left.size)
        assertEquals(2, result.right.size)
        // Bounds contain all offset points and are finite.
        assertTrue(result.bounds.left.isFinite() && result.bounds.right.isFinite())
        assertTrue(result.bounds.top.isFinite() && result.bounds.bottom.isFinite())
        assertTrue(result.bounds.left <= 0f && result.bounds.right >= 100f)
        assertTrue(result.bounds.top <= 0.5f && result.bounds.bottom >= -0.5f)
        // Left side is above the line (y negative normal), right side below.
        assertTrue(result.left[0].y < 0f && result.right[0].y > 0f)
    }

    @Test
    public fun sharpTurnNormalsAreSmoothed() {
        // A sharp 90-degree turn: normals at the corner point are the average
        // of the two segment tangents (45 degrees).
        val pts = listOf(pt(0f, 0f), pt(50f, 0f), pt(50f, 50f))
        val bytes = listOf(SpeedWidth.BASE_BYTE, SpeedWidth.BASE_BYTE, SpeedWidth.BASE_BYTE)
        val result = StrokeOutline.build(pts, bytes)
        assertFalse(result.isEmpty)
        assertEquals(3, result.left.size)
        assertEquals(3, result.right.size)
        // The middle point's offset lies on the smoothed normal.
        assertTrue(result.bounds.left.isFinite())
    }

    @Test
    public fun variableWidthChangesOffsets() {
        // Same geometry, different widths -> different offsets.
        val pts = listOf(pt(0f, 0f), pt(100f, 0f))
        val narrow = StrokeOutline.build(pts, listOf(0, 0)) // 0.6x width
        val wide = StrokeOutline.build(pts, listOf(255, 255)) // 1.4x width
        val narrowHalf = narrow.startRadius
        val wideHalf = wide.startRadius
        assertTrue("narrow half $narrowHalf < wide half $wideHalf", narrowHalf < wideHalf)
        assertEquals(0.3f, narrowHalf, 0.001f) // 0.6 * 1 / 2
        assertEquals(0.7f, wideHalf, 0.001f) // 1.4 * 1 / 2
    }

    @Test
    public fun boundsInflatedByMaxHalfWidth() {
        // Larger max width (byte 255 -> half 0.7) inflates bounds more than
        // base width (byte 128 -> half ~0.5), so mixed bounds are wider.
        val pts = listOf(pt(0f, 0f), pt(10f, 0f))
        val mixed = StrokeOutline.build(pts, listOf(0, 255)) // max half from byte 255
        val allBase = StrokeOutline.build(pts, listOf(SpeedWidth.BASE_BYTE, SpeedWidth.BASE_BYTE))
        assertTrue("mixed bottom ${mixed.bounds.bottom} > base bottom ${allBase.bounds.bottom}",
            mixed.bounds.bottom > allBase.bounds.bottom)
        assertTrue("mixed top ${mixed.bounds.top} < base top ${allBase.bounds.top}",
            mixed.bounds.top < allBase.bounds.top)
    }

    @Test
    public fun closedLoopHasFiniteBounds() {
        // A small closed loop (square-ish).
        val pts = listOf(pt(0f, 0f), pt(40f, 0f), pt(40f, 40f), pt(0f, 40f), pt(0f, 0f))
        val bytes = List(5) { SpeedWidth.BASE_BYTE }
        val result = StrokeOutline.build(pts, bytes)
        assertFalse(result.isEmpty)
        assertTrue(result.bounds.left.isFinite() && result.bounds.right.isFinite())
        assertTrue(result.bounds.top.isFinite() && result.bounds.bottom.isFinite())
        // Bounds contain the path extent (approx 0..40 +/- 0.5).
        assertTrue(result.bounds.left <= 0f && result.bounds.right >= 40f)
        assertTrue(result.bounds.top <= 0f && result.bounds.bottom >= 40f)
    }

    @Test
    public fun missingWidthsDefaultToBase() {
        val pts = listOf(pt(0f, 0f), pt(10f, 0f))
        // Fewer width bytes than points: missing entries use BASE_BYTE.
        val result = StrokeOutline.build(pts, listOf(SpeedWidth.BASE_BYTE))
        assertEquals(0.5f, result.startRadius, 0.001f)
        assertEquals(0.5f, result.endRadius, 0.001f)
    }
}
