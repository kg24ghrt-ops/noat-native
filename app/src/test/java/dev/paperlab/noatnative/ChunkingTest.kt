package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [chunk] (pure Kotlin, no Android types). */
public class ChunkingTest {

    private data class TestPoint(val x: Float, val y: Float)

    private fun split(points: List<TestPoint>, maxExtent: Float = CHUNK_MAX_EXTENT_PT): List<List<TestPoint>> =
        chunk(
            points,
            maxExtent,
            x = { p -> p.x },
            y = { p -> p.y },
            toPoint = { x, y -> TestPoint(x, y) }
        )

    private fun extentOf(pts: List<TestPoint>): Float {
        var minX = pts[0].x
        var maxX = pts[0].x
        var minY = pts[0].y
        var maxY = pts[0].y
        for (p in pts) {
            minX = kotlin.math.min(minX, p.x)
            maxX = kotlin.math.max(maxX, p.x)
            minY = kotlin.math.min(minY, p.y)
            maxY = kotlin.math.max(maxY, p.y)
        }
        return kotlin.math.max(maxX - minX, maxY - minY)
    }

    private val epsilon = 1e-4f

    @Test
    public fun emptyInputYieldsNoChunks() {
        assertEquals(emptyList<List<TestPoint>>(), split(emptyList()))
    }

    @Test
    public fun singlePointIsOneChunk() {
        val p = TestPoint(3f, 4f)
        assertEquals(listOf(listOf(p)), split(listOf(p)))
    }

    @Test
    public fun shortStrokeStaysOneChunk() {
        val points = listOf(
            TestPoint(10f, 10f), TestPoint(100f, 20f), TestPoint(50f, 90f), TestPoint(100f, 100f)
        )
        val chunks = split(points, CHUNK_MAX_EXTENT_PT)
        assertEquals(1, chunks.size)
        assertEquals(points, chunks[0])
    }

    @Test
    public fun exactlyAtMaxExtentStaysOneChunk() {
        val extent = CHUNK_MAX_EXTENT_PT
        val points = listOf(TestPoint(0f, 0f), TestPoint(extent, 0f), TestPoint(extent, extent))
        val chunks = split(points, extent)
        assertEquals(1, chunks.size)
        assertEquals(points, chunks[0])
    }

    @Test
    public fun longPolylineSplitsWithinExtent() {
        // 21 points spanning 0..1000 on the x axis: extent 1000 >> 256.
        val points = (0..20).map { TestPoint(it * 50f, 0f) }
        val chunks = split(points, CHUNK_MAX_EXTENT_PT)
        assertTrue("expected multiple chunks, got ${chunks.size}", chunks.size > 1)
        for (c in chunks) {
            assertTrue("chunk extent ${extentOf(c)} > ${CHUNK_MAX_EXTENT_PT}", extentOf(c) <= CHUNK_MAX_EXTENT_PT + epsilon)
        }
        // Consecutive chunks share their boundary point: no gaps.
        for (i in 0 until chunks.size - 1) {
            assertEquals("boundary mismatch at chunk $i", chunks[i].last(), chunks[i + 1].first())
        }
        // First and last original points are preserved.
        assertEquals(points.first(), chunks.first().first())
        assertEquals(points.last(), chunks.last().last())
    }

    @Test
    public fun twoPointSegmentAcrossThePageIsSubdivided() {
        val points = listOf(TestPoint(0f, 0f), TestPoint(1000f, 0f))
        val chunks = split(points, CHUNK_MAX_EXTENT_PT)
        assertTrue("expected subdivision, got ${chunks.size} chunks", chunks.size > 1)
        val flat = chunks.flatten()
        assertTrue("expected interpolated points, got ${flat.size}", flat.size > 2)
        assertEquals(TestPoint(0f, 0f), flat.first())
        assertEquals(TestPoint(1000f, 0f), flat.last())
        for (c in chunks) {
            assertTrue("chunk extent ${extentOf(c)} > ${CHUNK_MAX_EXTENT_PT}", extentOf(c) <= CHUNK_MAX_EXTENT_PT + epsilon)
        }
        for (i in 0 until chunks.size - 1) {
            assertEquals(chunks[i].last(), chunks[i + 1].first())
        }
        // No sub-segment exceeds maxExtent.
        for (i in 1 until flat.size) {
            val d = kotlin.math.abs(flat[i].x - flat[i - 1].x)
            assertTrue("sub-segment $d > ${CHUNK_MAX_EXTENT_PT}", d <= 256f + epsilon)
        }
    }

    @Test
    public fun defaultMaxExtentIsUsed() {
        val points = listOf(TestPoint(0f, 0f), TestPoint(300f, 0f), TestPoint(600f, 0f))
        val chunks = split(points)
        assertTrue("expected splitting with default extent 256, got ${chunks.size}", chunks.size > 1)
        for (c in chunks) {
            assertTrue(extentOf(c) <= CHUNK_MAX_EXTENT_PT + epsilon)
        }
    }

    @Test
    public fun diagonalSegmentIsSubdividedByLength() {
        val points = listOf(TestPoint(0f, 0f), TestPoint(1000f, 1000f))
        val chunks = split(points, CHUNK_MAX_EXTENT_PT)
        assertTrue(chunks.size > 1)
        val flat = chunks.flatten()
        // Euclidean length 1414 -> at least 6 sub-segments (ceil(1414/256)).
        assertTrue(flat.size >= 7)
        assertEquals(TestPoint(0f, 0f), flat.first())
        assertEquals(TestPoint(1000f, 1000f), flat.last())
    }
}
