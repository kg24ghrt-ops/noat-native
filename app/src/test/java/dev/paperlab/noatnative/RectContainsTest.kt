package dev.paperlab.noatnative

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [rectContains], the single hit-test predicate used by touch interception. */
public class RectContainsTest {

    @Test
    public fun chromeSizedRectContainsBottomEdge() {
        // Chrome top = 100, height = 290 -> bottom = 390.
        val left = 0f
        val top = 100f
        val right = 400f
        val bottom = 390f

        assertTrue(rectContains(10f, 320f, left, top, right, bottom))
        assertFalse(rectContains(10f, 50f, left, top, right, bottom))
        assertFalse(rectContains(10f, 400f, left, top, right, bottom))
    }

    @Test
    public fun edgesAndCornersAreInclusive() {
        assertTrue(rectContains(0f, 100f, 0f, 100f, 400f, 390f))
        assertTrue(rectContains(400f, 390f, 0f, 100f, 400f, 390f))
        assertTrue(rectContains(0f, 390f, 0f, 100f, 400f, 390f))
        assertTrue(rectContains(400f, 100f, 0f, 100f, 400f, 390f))
    }

    @Test
    public fun outsideOnEverySideIsFalse() {
        val l = 10f
        val t = 100f
        val r = 410f
        val b = 390f
        assertFalse(rectContains(9f, 200f, l, t, r, b))
        assertFalse(rectContains(411f, 200f, l, t, r, b))
        assertFalse(rectContains(200f, 99f, l, t, r, b))
        assertFalse(rectContains(200f, 391f, l, t, r, b))
    }
}
