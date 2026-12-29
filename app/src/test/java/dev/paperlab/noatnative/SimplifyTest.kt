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
}
