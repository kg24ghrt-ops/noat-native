package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [Simplify] (Ramer–Douglas–Peucker, tolerance 0.2 page units). */
public class SimplifyTest {

    private data class TestPoint(val x: Float, val y: Float)

    @Test
    public fun collinearPointsCollapseToEndpoints() {
        val points = listOf(
            TestPoint(0f, 0f),
            TestPoint(1f, 1f),
            TestPoint(2f, 2f),
            TestPoint(3f, 3f)
        )
        val kept = Simplify.simplify(points, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(2, kept.size)
        assertEquals(TestPoint(0f, 0f), kept[0])
        assertEquals(TestPoint(3f, 3f), kept[1])
    }

    @Test
    public fun sharpCornerIsKept() {
        // Middle point is 0.707 pt from the chord (0,0)-(1,1) > 0.2 pt tolerance.
        val points = listOf(TestPoint(0f, 0f), TestPoint(1f, 0f), TestPoint(1f, 1f))
        val kept = Simplify.simplify(points, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(3, kept.size)
        assertEquals(TestPoint(1f, 0f), kept[1])
    }

    @Test
    public fun shallowPointDroppedBelowTolerance() {
        // Middle point is 0.1 pt from the chord < 0.2 pt tolerance.
        val points = listOf(TestPoint(0f, 0f), TestPoint(10f, 0f), TestPoint(10f, 0.1f))
        val kept = Simplify.simplify(points, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(2, kept.size)
    }

    @Test
    public fun endpointsAreAlwaysPreserved() {
        val points = listOf(TestPoint(0f, 0f), TestPoint(10f, 0f), TestPoint(20f, 5f))
        val kept = Simplify.simplify(points, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertTrue(kept.first() == TestPoint(0f, 0f))
        assertTrue(kept.last() == TestPoint(20f, 5f))
    }

    @Test
    public fun smallListsPassThroughUnchanged() {
        assertEquals(
            emptyList<TestPoint>(),
            Simplify.simplify<TestPoint>(emptyList(), SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        )
        assertEquals(
            listOf(TestPoint(1f, 2f)),
            Simplify.simplify(listOf(TestPoint(1f, 2f)), SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        )
        assertEquals(
            listOf(TestPoint(1f, 2f), TestPoint(3f, 4f)),
            Simplify.simplify(
                listOf(TestPoint(1f, 2f), TestPoint(3f, 4f)), SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y }
            )
        )
    }

    @Test
    public fun defaultToleranceIs0_2Pt() {
        assertEquals(0.2f, SIMPLIFY_TOLERANCE_PT, 0f)
    }

    // --- simplifyWithWidths: widths stay aligned with kept points ---

    @Test
    public fun simplifyWithWidthsKeepsWidthsAligned() {
        val points = listOf(
            TestPoint(0f, 0f), TestPoint(10f, 0f), TestPoint(10f, 10f), TestPoint(20f, 10f)
        )
        val widths = listOf(10, 100, 200, 255)
        val (kept, keptWidths) = Simplify.simplifyWithWidths(points, widths, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(kept.size, keptWidths.size)
        // Each kept point's width matches the width at the same index in the input.
        for ((pt, w) in kept.zip(keptWidths)) {
            val idx = points.indexOf(pt)
            assertEquals("width for kept point $pt", widths[idx], w)
        }
    }

    @Test
    public fun simplifyWithWidthsEndpointsAlwaysKeptWithWidths() {
        // Middle point is shallow (0.1 pt from chord) < 0.2 tolerance -> dropped; endpoints kept.
        val points = listOf(TestPoint(0f, 0f), TestPoint(5f, 0.1f), TestPoint(10f, 0f))
        val widths = listOf(10, 200, 255)
        val (kept, keptWidths) = Simplify.simplifyWithWidths(points, widths, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(2, kept.size)
        assertEquals(TestPoint(0f, 0f), kept[0])
        assertEquals(TestPoint(10f, 0f), kept[1])
        assertEquals(10, keptWidths[0])
        assertEquals(255, keptWidths[1])
    }

    @Test
    public fun simplifyWithWidthsSmallListPassesThrough() {
        val points = listOf(TestPoint(1f, 2f), TestPoint(3f, 4f))
        val widths = listOf(50, 150)
        val (kept, keptWidths) = Simplify.simplifyWithWidths(points, widths, SIMPLIFY_TOLERANCE_PT, { it.x }, { it.y })
        assertEquals(points, kept)
        assertEquals(widths, keptWidths)
    }
}
