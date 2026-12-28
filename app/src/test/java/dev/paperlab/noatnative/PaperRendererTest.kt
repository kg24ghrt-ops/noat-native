package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure paper-rendering helpers in [PaperRenderer]. */
public class PaperRendererTest {

    private val spacing = 100f

    @Test
    public fun ruledLineSpacing402YdpiIsAbout110Point8Px() {
        val px = ruledLineSpacing(402f)
        assertEquals(110.8f, px, 0.1f)
    }

    @Test
    public fun firstLineIndexCountsFromOneSpacingBelowTop() {
        // Clip at the very top: the first visible line is line 1.
        assertEquals(1, firstLineIndex(0f, spacing))
        // Clip top lands exactly on line 1.
        assertEquals(1, firstLineIndex(100f, spacing))
        // Clip top is just below line 1: the next line is line 2.
        assertEquals(2, firstLineIndex(100.1f, spacing))
        assertEquals(3, firstLineIndex(200.1f, spacing))
    }

    @Test
    public fun lastLineIndexEndsAtTheLineAboveClipBottom() {
        assertEquals(1, lastLineIndex(100f, spacing))
        // Clip bottom sits between lines 1 and 2: line 2 is not fully inside.
        assertEquals(1, lastLineIndex(199.9f, spacing))
        assertEquals(2, lastLineIndex(200f, spacing))
        assertEquals(0, lastLineIndex(50f, spacing)) // above the first line
    }

    @Test
    public fun clipBetweenTwoLinesYieldsNoLinesToDraw() {
        val first = firstLineIndex(150f, spacing) // ceil(1.5) = 2
        val last = lastLineIndex(150f, spacing)   // floor(1.5) = 1
        assertTrue(last < first)
    }

    @Test
    public fun onePixelClipWidenedKeepsEdgeLine() {
        // With the 1 px widening, top=101..bottom=150 covers line 1 (y=100).
        val first = firstLineIndex(101f - 1f, spacing) // ceil(1.0) = 1
        val last = lastLineIndex(150f + 1f, spacing)   // floor(1.51) = 1
        assertTrue(first <= last)
        assertEquals(1, first)
        assertEquals(1, last)

        // Without the widening, top=103..bottom=150 misses line 1 (y=100)
        // and line 2 (y=200) is below the clip.
        val firstNoWiden = firstLineIndex(103f, spacing) // ceil(1.03) = 2
        val lastNoWiden = lastLineIndex(150f, spacing)   // floor(1.5) = 1
        assertTrue(lastNoWiden < firstNoWiden)
    }

    @Test
    public fun blendRulingOverPaperIsFullyOpaque() {
        val paper = 0xFFF8F1E6.toInt()
        val ruling = 0x99B3E5FC.toInt() // semi-transparent light blue
        val blended = blendRulingOverPaper(ruling, paper)
        // 0.6 * ruling + 0.4 * paper per channel: (207, 234, 243) with opaque alpha
        assertEquals(0xFFCFEAF3.toInt(), blended)
    }
}
