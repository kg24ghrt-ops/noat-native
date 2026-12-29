package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

/** Unit tests for the pure text geometry helpers (no Android types). */
public class TextGeometryTest {

    private val spacing = RULING_SPACING_PT

    private fun itemWithLines(vararg lineBounds: TextBounds): TextItem {
        val item = TextItem("x", 0f, FIRST_RULED_LINE_INDEX)
        item.layout = TextLayout(
            lineBounds.map { TextLine(0, 1, it) },
            unionBounds(lineBounds.toList())!!
        )
        return item
    }

    // --- lastRuledLineIndex / baselineY ---

    @Test
    public fun lastRuledLineIndexIsFloorOfPageHeightOverSpacing() {
        assertEquals(floor(PAGE_HEIGHT / spacing).toInt(), lastRuledLineIndex())
        // 709 / (7*72/25.4) ≈ 35.73 -> 35.
        assertEquals(35, lastRuledLineIndex())
    }

    @Test
    public fun baselineYSitsOnRuleLifted() {
        assertEquals(2 * spacing - BASELINE_LIFT_PT, baselineY(2), 0.0001f)
        assertEquals(0 * spacing - BASELINE_LIFT_PT, baselineY(0), 0.0001f)
        // Monotonically increasing with the line index.
        assertTrue(baselineY(10) > baselineY(5))
        assertTrue(baselineY(35) > baselineY(34))
    }

    // --- clamps and tap-to-line mapping ---

    @Test
    public fun clampTextXBoundsToValidRange() {
        assertEquals(TEXT_MIN_X_PT, clampTextX(-100f), 0.0001f)
        assertEquals(TEXT_MIN_X_PT, clampTextX(0f), 0.0001f)
        assertEquals(PAGE_WIDTH - TEXT_X_RIGHT_RESERVE_PT, clampTextX(PAGE_WIDTH), 0.0001f)
        assertEquals(PAGE_WIDTH - TEXT_X_RIGHT_RESERVE_PT, clampTextX(10000f), 0.0001f)
        assertEquals(100f, clampTextX(100f), 0.0001f)
    }

    @Test
    public fun clampLineIndexBoundsToValidRange() {
        assertEquals(FIRST_RULED_LINE_INDEX, clampLineIndex(0))
        assertEquals(FIRST_RULED_LINE_INDEX, clampLineIndex(-5))
        assertEquals(lastRuledLineIndex(), clampLineIndex(9999))
        assertEquals(10, clampLineIndex(10))
    }

    @Test
    public fun lineIndexForTapSelectsRuleBelowTap() {
        // A tap in the band above rule line i selects rule i.
        assertEquals(5, lineIndexForTap(4.5f * spacing))
        assertEquals(5, lineIndexForTap(5f * spacing)) // exactly on the line
        assertEquals(5, lineIndexForTap(4.999f * spacing))
    }

    @Test
    public fun lineIndexForTapClampsToValidRange() {
        assertEquals(FIRST_RULED_LINE_INDEX, lineIndexForTap(0f))
        assertEquals(FIRST_RULED_LINE_INDEX, lineIndexForTap(0.5f * spacing))
        assertEquals(lastRuledLineIndex(), lineIndexForTap(10000f))
        assertEquals(lastRuledLineIndex(), lineIndexForTap(PAGE_HEIGHT))
    }

    // --- caret lookup ---

    @Test
    public fun caretLineAndOffsetFindsLineFromRanges() {
        val lines = listOf(
            TextLine(0, 3, TextBounds(0f, 0f, 1f, 1f)),
            TextLine(4, 7, TextBounds(0f, 0f, 1f, 1f)),
            TextLine(8, 10, TextBounds(0f, 0f, 1f, 1f))
        )
        assertEquals(0 to 0, caretLineAndOffset(lines, 0))
        assertEquals(0 to 2, caretLineAndOffset(lines, 2))
        // A caret exactly at the end of a line stays on that line (offset =
        // the line's visible length), it does not jump to the next line.
        assertEquals(0 to 3, caretLineAndOffset(lines, 3))
        assertEquals(1 to 2, caretLineAndOffset(lines, 6))
        assertEquals(1 to 3, caretLineAndOffset(lines, 7))
        assertEquals(2 to 2, caretLineAndOffset(lines, 10))
        // Beyond the text: last line, offset clamped to the line length.
        assertEquals(2 to 2, caretLineAndOffset(lines, 99))
    }

    @Test
    public fun caretAtEndOfNewlineBrokenLineStaysOnThatLine() {
        // "ab\ncd": the layout engine trims the '\n' from line 0's range, so
        // line 0 holds "ab" at [0, 2) and line 1 holds "cd" at [3, 5).
        val lines = listOf(
            TextLine(0, 2, TextBounds(0f, 0f, 1f, 1f)),
            TextLine(3, 5, TextBounds(0f, 0f, 1f, 1f))
        )
        // Caret exactly at the end of the newline-broken line stays on it.
        assertEquals(0 to 2, caretLineAndOffset(lines, 2))
        // One past the break: start of the next line.
        assertEquals(1 to 0, caretLineAndOffset(lines, 3))
    }

    @Test
    public fun caretLineAndOffsetEmptyLines() {
        assertEquals(0 to 0, caretLineAndOffset(emptyList(), 5))
    }

    // --- circle-rect hit test ---

    @Test
    public fun circleHitsRectInsideOutsideEdges() {
        val rect = TextBounds(0f, 0f, 10f, 10f)
        assertTrue(circleHitsRect(5f, 5f, 1f, rect)) // inside
        assertTrue(circleHitsRect(12f, 5f, 2f, rect)) // exactly at radius
        assertFalse(circleHitsRect(13f, 5f, 2f, rect)) // beyond radius
        assertTrue(circleHitsRect(-1f, -1f, 2f, rect)) // diagonal corner, dist ~1.41
        assertFalse(circleHitsRect(-2f, -2f, 1f, rect)) // diagonal corner miss
        assertTrue(circleHitsRect(10f, 0f, 0f, rect)) // zero radius on the corner
        assertFalse(circleHitsRect(10.5f, 0f, 0f, rect))
    }

    @Test
    public fun textItemHitsCircleTestsPerLineBounds() {
        val item = itemWithLines(
            TextBounds(0f, 0f, 20f, 12f),
            TextBounds(0f, 20f, 15f, 32f)
        )
        assertTrue(textItemHitsCircle(item, 5f, 25f, 3f)) // inside line 2
        assertTrue(textItemHitsCircle(item, 5f, 5f, 1f)) // inside line 1
        assertTrue(textItemHitsCircle(item, 17f, 26f, 3f)) // near line 2's right edge (dx = 2 <= r)
        assertFalse(textItemHitsCircle(item, 5f, 16f, 2f)) // gap between the lines
        assertFalse(textItemHitsCircle(item, 100f, 100f, 5f)) // far away
    }

    @Test
    public fun textItemWithoutLayoutNeverHits() {
        val item = TextItem("orphan", 10f, 3)
        assertFalse(textItemHitsCircle(item, 10f, 50f, 100f))
    }

    // --- tap target lookup ---

    @Test
    public fun textTapTargetFindsItemAndExpandsBounds() {
        val a = itemWithLines(TextBounds(0f, 0f, 100f, 12f))
        val far = itemWithLines(TextBounds(300f, 300f, 400f, 312f))
        val items = listOf(a, far)
        assertEquals(a, textTapTarget(items, 50f, 5f))
        // Expanded by 6 pt on all sides.
        assertEquals(a, textTapTarget(items, 105f, 5f))
        assertEquals(a, textTapTarget(items, -5f, 5f))
        assertEquals(a, textTapTarget(items, 50f, 17.5f))
        assertNull(textTapTarget(items, 107f, 5f))
        assertNull(textTapTarget(items, 50f, 19f))
    }

    @Test
    public fun textTapTargetPrefersTopmostItem() {
        val bottom = itemWithLines(TextBounds(0f, 0f, 100f, 12f))
        val top = itemWithLines(TextBounds(0f, 5f, 100f, 17f))
        // Both contain (50, 8): the later item is drawn on top.
        assertEquals(top, textTapTarget(listOf(bottom, top), 50f, 8f))
        // Same list reversed: now `bottom` is the later (topmost) item.
        assertEquals(bottom, textTapTarget(listOf(top, bottom), 50f, 8f))
    }

    @Test
    public fun textTapTargetSkipsItemsWithoutLayout() {
        val orphan = TextItem("orphan", 0f, 3)
        val laid = itemWithLines(TextBounds(0f, 0f, 10f, 10f))
        assertNull(textTapTarget(listOf(orphan), 5f, 5f))
        assertEquals(laid, textTapTarget(listOf(orphan, laid), 5f, 5f))
    }

    // --- bounds union ---

    @Test
    public fun unionBoundsMergesRects() {
        val merged = unionBounds(
            listOf(
                TextBounds(0f, 0f, 1f, 1f),
                TextBounds(5f, -5f, 6f, 6f)
            )
        )!!
        assertEquals(0f, merged.minX, 0.0001f)
        assertEquals(-5f, merged.minY, 0.0001f)
        assertEquals(6f, merged.maxX, 0.0001f)
        assertEquals(6f, merged.maxY, 0.0001f)
    }

    @Test
    public fun unionBoundsEmptyIsNull() {
        assertNull(unionBounds(emptyList<TextBounds>()))
    }
}