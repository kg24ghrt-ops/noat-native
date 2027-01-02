package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure page-space selection geometry in [TextSelection.kt]:
 * hit-testing offsets, selection highlight rects and word ranges. Uses a fake
 * monospace [measure] (6 pt per char) instead of the Android typed-text paint.
 */
public class TextSelectionTest {

    private val measure: (Int, Int) -> Float = { start, end -> (end - start) * 6f }

    private fun line(start: Int, end: Int, x: Float = 35f, top: Float = 0f, bottom: Float = 12f) =
        TextLine(start, end, TextBounds(x, top, x + (end - start) * 6f, bottom))

    // --- offsetForPoint -----------------------------------------------------

    @Test
    public fun emptyLayoutReturnsZero() {
        assertEquals(0, offsetForPoint(emptyList(), "", measure, 10f, 10f))
    }

    @Test
    public fun xBeforeLineStartReturnsLineStart() {
        // The retained second line starts at absolute offset 3.
        assertEquals(3, offsetForPoint(listOf(line(3, 8, x = 100f)), "abcde fg", measure, 0f, 6f))
    }

    @Test
    public fun xAfterLineEndReturnsLineEnd() {
        assertEquals(8, offsetForPoint(listOf(line(3, 8, x = 100f)), "abcde fg", measure, 1000f, 6f))
    }

    @Test
    public fun xSnapsToNearestCaretPosition() {
        // 3 chars wide == 18 pt; the midpoint of char 4 (index 3) sits at 21 pt.
        assertEquals(3, offsetForPoint(listOf(line(0, 5)), "abcde", measure, 35f + 18.6f, 6f))
        // Halfway into char 3 -> caret ends up before it.
        assertEquals(2, offsetForPoint(listOf(line(0, 5)), "abcde", measure, 35f + 14.9f, 6f))
    }

    @Test
    public fun betweenLinesPicksTheNearerLine() {
        val first = line(0, 5, x = 35f, top = 0f, bottom = 10f)
        val second = line(5, 9, x = 35f, top = 30f, bottom = 40f)
        // y closer to the first line's interval.
        assertEquals(2, offsetForPoint(listOf(first, second), "abcde\nbcd", measure, 35f + 15f, 13f))
        // y in the gap, but nearer the second line's interval; midpoint of
        // char 6 sits at 9 pt of line-relative x.
        assertEquals(6, offsetForPoint(listOf(first, second), "abcde\nbcd", measure, 35f + 9f, 28.9f))
    }

    @Test
    public fun secondLineOffsetsAreAbsolute() {
        val first = line(0, 5, x = 35f, top = 0f, bottom = 10f)
        val second = line(5, 9, x = 35f, top = 30f, bottom = 40f)
        // x near the end of the second line: absolute offset (not line-relative).
        assertEquals(8, offsetForPoint(listOf(first, second), "abcde\nbcd", measure, 35f + 17f, 35f))
    }

    // --- selectionRects ------------------------------------------------------

    @Test
    public fun collapsedSelectionProducesNoRects() {
        assertTrue(selectionRects(listOf(line(0, 5)), 2, 2, measure).isEmpty())
    }

    @Test
    public fun rectCoversExactSelectedSpan() {
        val rects = selectionRects(listOf(line(0, 5)), 1, 4, measure)
        assertEquals(1, rects.size)
        assertEquals(35f + 6f, rects[0].minX, 0.001f)
        assertEquals(35f + 24f, rects[0].maxX, 0.001f)
        assertEquals(0f, rects[0].minY, 0.001f)
        assertEquals(12f, rects[0].maxY, 0.001f)
    }

    @Test
    public fun rectSpansWrappedLines() {
        val first = line(0, 5, x = 35f, top = 0f, bottom = 10f)
        val second = line(5, 9, x = 35f, top = 30f, bottom = 40f)
        val rects = selectionRects(listOf(first, second), 3, 7, measure)
        assertEquals(2, rects.size)
        // First line: from char 3 to its end (char 5).
        assertEquals(35f + 18f, rects[0].minX, 0.001f)
        assertEquals(35f + 30f, rects[0].maxX, 0.001f)
        // Second line: from its start to char 7 (absolute) = 2 chars in.
        assertEquals(35f, rects[1].minX, 0.001f)
        assertEquals(35f + 12f, rects[1].maxX, 0.001f)
        assertEquals(30f, rects[1].minY, 0.001f)
    }

    @Test
    public fun selectionOutsideTextProducesNoRects() {
        assertTrue(selectionRects(listOf(line(0, 5)), 7, 9, measure).isEmpty())
    }

    // --- wordRangeAt ---------------------------------------------------------

    @Test
    public fun wordInMiddleSelectsWholeWord() {
        // "hello world" — caret inside "world" at index 8.
        assertEquals(OffsetRange(6, 11), wordRangeAt("hello world", 8))
    }

    @Test
    public fun caretAfterWordSelectsThatWord() {
        // Caret right after "hello" (index 5) selects "hello".
        assertEquals(OffsetRange(0, 5), wordRangeAt("hello world", 5))
    }

    @Test
    public fun caretBetweenSpacesIsCollapsed() {
        // Double space: the caret between the two spaces is on a non-word char on both sides.
        assertEquals(OffsetRange(6, 6), wordRangeAt("hello  world", 6))
    }

    @Test
    public fun caretAtStartSelectsFirstWord() {
        assertEquals(OffsetRange(0, 5), wordRangeAt("hello world", 0))
    }

    @Test
    public fun latexCommandSelectsCommandName() {
        // "\\frac{12}" — caret inside "frac".
        assertEquals(OffsetRange(1, 5), wordRangeAt("\\frac{12}", 3))
    }

    @Test
    public fun underscoreIsPartOfWord() {
        // LaTeX-ish identifier: alpha_1 (indices 0..6).
        assertEquals(OffsetRange(0, 7), wordRangeAt("alpha_1", 3))
    }

    @Test
    public fun emptyTextReturnsZeroRange() {
        assertEquals(OffsetRange(0, 0), wordRangeAt("", 0))
    }

    @Test
    public fun caretAtEndSelectsLastWord() {
        assertEquals(OffsetRange(6, 11), wordRangeAt("hello world", 11))
    }
}
