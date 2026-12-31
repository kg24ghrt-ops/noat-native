package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [bottomScreenPx]: the keyboard/palette-free bottom bound.
 * Pure Kotlin, no Android types.
 */
public class PageInsetsTest {

    @Test
    public fun bottomScreenExcludesPaletteHeightOnce() {
        // Keyboard open: viewport 1200 px, margin 36 px, palette 330 px.
        // The palette height must be subtracted exactly once (the viewport already
        // excludes the bottom padding, so subtracting view.height - visible.top would
        // subtract the keyboard height twice).
        assertEquals(834f, bottomScreenPx(1200f, 36f, 330f), 0f)
    }

    @Test
    public fun bottomScreenWithNoPaletteSubtractsOnlyMargin() {
        // No palette laid out yet (height 0): subtract only the margin.
        assertEquals(1164f, bottomScreenPx(1200f, 36f, 0f), 0f)
    }

    @Test
    public fun bottomScreenCanBeNegativeWhenPaletteExceedsViewport() {
        assertEquals(-266f, bottomScreenPx(100f, 36f, 330f), 0f)
    }
}
