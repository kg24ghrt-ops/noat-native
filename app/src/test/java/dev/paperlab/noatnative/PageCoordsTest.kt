package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for the view -> page coordinate conversion. */
public class PageCoordsTest {

    @Test
    public fun viewToPage_withoutInsets_isIdentity() {
        assertEquals(PagePoint(100f, 100f), viewToPage(100f, 100f, 0f, 0f))
    }

    @Test
    public fun viewToPage_withNonZeroTopInsets_subtractsTop() {
        // Simulate a status bar inset of 48px at the top.
        assertEquals(PagePoint(100f, 100f), viewToPage(100f, 148f, 0f, 48f))
    }

    @Test
    public fun viewToPage_withLeftAndTopInsets_subtractsBoth() {
        assertEquals(PagePoint(176f, 252f), viewToPage(200f, 300f, 24f, 48f))
    }
}
