package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure [strokeBounds] function. */
public class CanvasStrokeRendererTest {

    @Test
    public fun strokeBoundsExpansionUsesWidth() {
        // Two different widths on the same points must give different bounds.
        val points = listOf(StrokePoint(10f, 20f), StrokePoint(30f, 40f))
        val narrow = strokeBounds(points, 2f, { it.x }, { it.y })!!
        val wide = strokeBounds(points, 10f, { it.x }, { it.y })!!
        assertEquals(9f, narrow.minX, 0.001f)   // 10 - 1
        assertEquals(19f, narrow.minY, 0.001f)  // 20 - 1
        assertEquals(31f, narrow.maxX, 0.001f)  // 30 + 1
        assertEquals(41f, narrow.maxY, 0.001f)  // 40 + 1
        assertEquals(5f, wide.minX, 0.001f)     // 10 - 5
        assertEquals(15f, wide.minY, 0.001f)    // 20 - 5
        assertEquals(35f, wide.maxX, 0.001f)    // 30 + 5
        assertEquals(45f, wide.maxY, 0.001f)    // 40 + 5
    }

    @Test
    public fun strokeBoundsOnePoint() {
        val bounds = strokeBounds(listOf(StrokePoint(5f, 7f)), 4f, { it.x }, { it.y })!!
        assertEquals(3f, bounds.minX, 0.001f)   // 5 - 2
        assertEquals(5f, bounds.minY, 0.001f)   // 7 - 2
        assertEquals(7f, bounds.maxX, 0.001f)   // 5 + 2
        assertEquals(9f, bounds.maxY, 0.001f)   // 7 + 2
    }

    @Test
    public fun strokeBoundsHorizontalLine() {
        val points = listOf(StrokePoint(0f, 10f), StrokePoint(100f, 10f))
        val bounds = strokeBounds(points, 2f, { it.x }, { it.y })!!
        assertEquals(-1f, bounds.minX, 0.001f)
        assertEquals(9f, bounds.minY, 0.001f)   // 10 - 1
        assertEquals(101f, bounds.maxX, 0.001f)
        assertEquals(11f, bounds.maxY, 0.001f)  // 10 + 1
    }

    @Test
    public fun strokeBoundsEmptyReturnsNull() {
        assertNull(strokeBounds(emptyList<StrokePoint>(), 2f, { it.x }, { it.y }))
    }
}
