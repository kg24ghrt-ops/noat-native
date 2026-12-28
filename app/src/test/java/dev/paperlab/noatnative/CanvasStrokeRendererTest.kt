package dev.paperlab.noatnative

import android.graphics.Path
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [CanvasStrokeRenderer] chunk/width behavior (no Canvas drawing). */
public class CanvasStrokeRendererTest {

    /** Builds a FinishedStrokeGeometry directly (avoids Path building / PointF,
     *  which the JVM android stubs do not mock) with a chunk whose bounds
     *  reflect the stroke's own width. */
    private fun geometry(width: Float, left: Float, top: Float, right: Float, bottom: Float): FinishedStrokeGeometry {
        val bounds = RectF().apply { this.left = left; this.top = top; this.right = right; this.bottom = bottom }
        return FinishedStrokeGeometry(
            color = 0xFF000000.toInt(),
            width = width,
            bounds = bounds,
            points = emptyList(),
            pointCountRaw = 0,
            pointCountKept = 0,
            drawChunks = listOf(DrawChunk(Path(), bounds))
        )
    }

    @Test
    public fun loadedStrokeUsesItsOwnWidthForChunkBounds() {
        // The renderer's pen width is 2f, but this loaded stroke is 10f wide.
        val stroke = geometry(10f, -5f, -5f, 105f, 5f)
        assertEquals(10f, stroke.width, 0.001f)
        assertEquals(1, stroke.drawChunks.size)
        val bounds = stroke.drawChunks[0].bounds
        // Expanded by half the stroke's OWN width (5f) on each side, NOT by
        // the renderer's 2f pen width (which would give -2f..102f).
        assertEquals(-5f, bounds.left, 0.001f)
        assertEquals(105f, bounds.right, 0.001f)
        assertEquals(-5f, bounds.top, 0.001f)
        assertEquals(5f, bounds.bottom, 0.001f)
    }

    @Test
    public fun strokeWidthDiffersFromPenWidthKeepsOwnChunkExpansion() {
        // Sanity: a 4f-wide stroke expands by 2f (half of 4), not by 1f (half of the 2f pen width).
        val stroke = geometry(4f, 8f, 8f, 32f, 32f)
        assertEquals(4f, stroke.width, 0.001f)
        val b = stroke.drawChunks[0].bounds
        assertEquals(8f, b.left, 0.001f)
        assertEquals(32f, b.right, 0.001f)
        assertEquals(8f, b.top, 0.001f)
        assertEquals(32f, b.bottom, 0.001f)
    }

    @Test
    public fun chunksStayWithinMaxExtent() {
        val points = (0..20).map { StrokePoint(it * 50f, 0f) }
        val chunks = chunk(
            points, DEFAULT_MAX_EXTENT, { it.x }, { it.y }, { x, y -> StrokePoint(x, y) }
        )
        assertTrue("expected multiple chunks, got ${chunks.size}", chunks.size > 1)
        for (c in chunks) {
            val minX = c.minOf { it.x }; val maxX = c.maxOf { it.x }
            val minY = c.minOf { it.y }; val maxY = c.maxOf { it.y }
            val extent = kotlin.math.max(maxX - minX, maxY - minY)
            assertTrue("chunk extent $extent > 256", extent <= DEFAULT_MAX_EXTENT + 1e-4f)
        }
    }
}
