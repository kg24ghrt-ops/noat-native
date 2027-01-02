package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [ColorMatch] (pure tolerance comparison, no Android). */
public class ColorMatchTest {

    @Test
    public fun identicalColorsMatch() {
        val c = floatArrayOf(0.5f, 0.6f, 0.7f, 1.0f)
        assertTrue(ColorMatch.matches(c, c))
    }

    @Test
    public fun withinToleranceMatches() {
        // Each channel differs by 4/255 < 8/255 tolerance.
        val a = floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)
        val b = floatArrayOf(0.5157f, 0.5157f, 0.5157f, 1.0f)
        assertTrue(ColorMatch.matches(a, b))
    }

    @Test
    public fun atToleranceMatches() {
        // Difference exactly 8/255 matches (<= tolerance).
        val a = floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)
        val b = floatArrayOf(0.5f + 8f / 255f, 0.5f, 0.5f, 1.0f)
        assertTrue(ColorMatch.matches(a, b))
    }

    @Test
    public fun beyondToleranceDoesNotMatch() {
        // Difference 9/255 > 8/255 tolerance.
        val a = floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)
        val b = floatArrayOf(0.5f + 9f / 255f, 0.5f, 0.5f, 1.0f)
        assertFalse(ColorMatch.matches(a, b))
    }

    @Test
    public fun alphaIncludedInTolerance() {
        val a = floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)
        val b = floatArrayOf(0.5f, 0.5f, 0.5f, 0.95f) // alpha differs 0.05 > 8/255
        assertFalse(ColorMatch.matches(a, b))
    }

    @Test
    public fun wrongArraySizeDoesNotMatch() {
        assertFalse(ColorMatch.matches(floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f, 1.0f)))
    }

    @Test
    public fun toleranceIs8Over255() {
        assertEquals(8f / 255f, ColorMatch.TOLERANCE, 0.0001f)
    }

    @Test
    public fun luminanceMatch() {
        assertTrue(ColorMatch.matchesLuminance(0.5f, 0.5f + 8f / 255f))
        assertFalse(ColorMatch.matchesLuminance(0.5f, 0.5f + 9f / 255f))
    }
}
