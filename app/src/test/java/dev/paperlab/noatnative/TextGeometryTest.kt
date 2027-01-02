package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import dev.paperlab.noatnative.math.MathLayout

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
    public fun newTextXMarginStrip() {
        assertEquals(TEXT_MARGIN_START_X_PT, newTextX(-100f), 0.0001f)
        assertEquals(TEXT_MARGIN_START_X_PT, newTextX(0f), 0.0001f)
        assertEquals(TEXT_MARGIN_START_X_PT, newTextX(MARGIN_X_PT - 1f), 0.0001f)
    }

    @Test
    public fun newTextXBody() {
        // Exactly on the margin line counts as body.
        assertEquals(TEXT_START_X_PT, newTextX(MARGIN_X_PT), 0.0001f)
        assertEquals(TEXT_START_X_PT, newTextX(100f), 0.0001f)
        assertEquals(TEXT_START_X_PT, newTextX(PAGE_WIDTH), 0.0001f)
    }

    @Test
    public fun newTextXStartValues() {
        assertEquals(6f, TEXT_MARGIN_START_X_PT, 0.0001f)
        assertEquals(MARGIN_X_PT + 4f, TEXT_START_X_PT, 0.0001f)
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

    // --- tap target lookup (line band, same side of the margin line) ---

    private fun linedItem(text: String, x: Float, lineIndex: Int, lineCount: Int): TextItem {
        val item = TextItem(text, x, lineIndex)
        val lines = (0 until lineCount).map { n ->
            TextLine(0, 1, TextBounds(x, baselineY(lineIndex + n), x + 10f, baselineY(lineIndex + n) + 12f))
        }
        item.layout = TextLayout(lines, unionBounds(lines.map { it.bounds })!!)
        return item
    }

    @Test
    public fun textTapTargetFindsItemOnTappedLine() {
        val a = linedItem("short body item", TEXT_START_X_PT, 5, 1)
        // Far-right tap on the short item's single line still edits it.
        assertEquals(a, textTapTarget(listOf(a), PAGE_WIDTH - 10f, baselineY(5)))
        // Another line does not match.
        assertNull(textTapTarget(listOf(a), 100f, baselineY(20)))
    }

    @Test
    public fun textTapTargetSecondWrappedLineEditsItem() {
        // A multi-line item covers lines 5, 6, 7; tapping line 6 edits it.
        val item = linedItem("a much longer item that wraps across several ruled lines", TEXT_START_X_PT, 5, 3)
        assertEquals(item, textTapTarget(listOf(item), TEXT_START_X_PT + 10f, baselineY(6)))
    }

    @Test
    public fun textTapTargetEmptyLineReturnsNull() {
        assertNull(textTapTarget(emptyList(), 100f, baselineY(10)))
        val item = linedItem("x", TEXT_START_X_PT, 5, 1)
        assertNull(textTapTarget(listOf(item), 100f, baselineY(30)))
    }

    @Test
    public fun textTapTargetRespectsMarginSide() {
        val marginItem = linedItem("m", TEXT_MARGIN_START_X_PT, 5, 1) // x = 6 < MARGIN_X_PT
        val bodyItem = linedItem("b", TEXT_START_X_PT, 5, 1) // x = 35 >= MARGIN_X_PT
        val y = baselineY(5)
        val both = listOf(marginItem, bodyItem)
        // Margin-side tap hits the margin item, not the body item.
        assertEquals(marginItem, textTapTarget(both, 10f, y))
        assertNull(textTapTarget(listOf(bodyItem), 10f, y))
        // Body-side tap hits the body item, not the margin item.
        assertEquals(bodyItem, textTapTarget(both, 100f, y))
        assertNull(textTapTarget(listOf(marginItem), 100f, y))
    }

    @Test
    public fun textTapTargetTopmostWins() {
        val bottom = linedItem("bottom", TEXT_START_X_PT, 5, 1)
        val top = linedItem("top", TEXT_START_X_PT, 5, 1)
        // Both cover line 5 on the body side: the later item is on top.
        assertEquals(top, textTapTarget(listOf(bottom, top), 100f, baselineY(5)))
        assertEquals(bottom, textTapTarget(listOf(top, bottom), 100f, baselineY(5)))
    }

    @Test
    public fun textTapTargetMathItemCoversUpwardBands() {
        // Math item on line 5 whose box reaches up to cover lines 4 and 5.
        val item = TextItem("\\frac{1}{2}", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(20f, 15f, 10f) // height+depth = 25 -> bandCount = 2
        val y5 = baselineY(5)
        assertEquals(item, textTapTarget(listOf(item), TEXT_START_X_PT + 10f, baselineY(4)))
        assertEquals(item, textTapTarget(listOf(item), TEXT_START_X_PT + 10f, y5))
        assertNull(textTapTarget(listOf(item), TEXT_START_X_PT + 10f, baselineY(6)))
    }

    @Test
    public fun textTapTargetMathRespectsMarginSide() {
        val marginItem = TextItem("m", TEXT_MARGIN_START_X_PT, 5, ItemKind.MATH)
        marginItem.mathLayout = MathLayout(10f, 10f, 10f) // bandCount 2: covers 4..5
        val bodyItem = TextItem("b", TEXT_START_X_PT, 5, ItemKind.MATH)
        bodyItem.mathLayout = MathLayout(10f, 10f, 10f)
        val y = baselineY(5)
        assertEquals(marginItem, textTapTarget(listOf(marginItem, bodyItem), 10f, y))
        assertNull(textTapTarget(listOf(bodyItem), 10f, y))
        assertEquals(bodyItem, textTapTarget(listOf(marginItem, bodyItem), 100f, y))
        assertNull(textTapTarget(listOf(marginItem), 100f, y))
    }

    @Test
    public fun textTapTargetSkipsMathWithoutLayout() {
        val y = baselineY(5)
        val orphan = TextItem("\\pi", TEXT_START_X_PT, 5, ItemKind.MATH)
        assertNull(textTapTarget(listOf(orphan), 100f, y))
    }

    @Test
    public fun textTapTargetClampsToFirstAndLastRuledLine() {
        val first = linedItem("first", TEXT_START_X_PT, FIRST_RULED_LINE_INDEX, 1)
        // A tap far above the first ruled line clamps to it.
        assertEquals(first, textTapTarget(listOf(first), 100f, 0f))
        val last = linedItem("last", TEXT_START_X_PT, lastRuledLineIndex(), 1)
        // A tap at the bottom of the sheet clamps to the last ruled line.
        assertEquals(last, textTapTarget(listOf(last), 100f, PAGE_HEIGHT))
    }

    @Test
    public fun textTapTargetSkipsItemsWithoutLayout() {
        val y = baselineY(FIRST_RULED_LINE_INDEX)
        val orphan = TextItem("orphan", 0f, FIRST_RULED_LINE_INDEX)
        val laid = linedItem("laid", 0f, FIRST_RULED_LINE_INDEX, 1)
        assertNull(textTapTarget(listOf(orphan), 5f, y))
        assertEquals(laid, textTapTarget(listOf(orphan, laid), 5f, y))
    }

    // --- coveredLines ---

    @Test
    public fun coveredLinesTextExtendsDownward() {
        val item = linedItem("wrapped text item", TEXT_START_X_PT, 5, 3)
        assertEquals(5..7, coveredLines(item))
    }

    @Test
    public fun coveredLinesMathExtendsUpward() {
        val item = TextItem("\\frac{1}{2}", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(20f, 30f, 10f)
        // height+depth = 40 pt, spacing ≈ 19.84 pt -> bandCount = 3 -> lines 3..5.
        assertEquals(3..5, coveredLines(item))
    }

    @Test
    public fun coveredLinesMathSingleBand() {
        val item = TextItem("\\pi", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(10f, 10f, 4f)
        assertEquals(5..5, coveredLines(item))
    }

    @Test
    public fun coveredLinesFallbackMathCoversItsOwnLine() {
        // A fallback box (invalid LaTeX or engine not ready) covers just its
        // baseline rule, since it has no real box metrics.
        val item = TextItem("\\not a formula {", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(40f, TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)
        assertEquals(5..5, coveredLines(item))
    }

    @Test
    public fun textTapTargetHitsFallbackMathItem() {
        val item = TextItem("\\not a formula {", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(40f, TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)
        // Tapping the baseline rule of the fallback math item edits it.
        assertEquals(item, textTapTarget(listOf(item), TEXT_START_X_PT + 10f, baselineY(5)))
        // Tapping another line does not.
        assertNull(textTapTarget(listOf(item), TEXT_START_X_PT + 10f, baselineY(20)))
    }

    @Test
    public fun textItemHitsCircleHitsFallbackMathBox() {
        val item = TextItem("\\not a formula {", TEXT_START_X_PT, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(40f, TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)
        val base = baselineY(5)
        // Inside the fallback box (which extends up TEXT_SIZE_PT and down BASELINE_LIFT_PT).
        assertTrue(textItemHitsCircle(item, TEXT_START_X_PT + 20f, base - 5f, 2f))
        assertTrue(textItemHitsCircle(item, TEXT_START_X_PT + 20f, base + 1f, 2f))
        // Outside the box does not hit.
        assertFalse(textItemHitsCircle(item, TEXT_START_X_PT + 100f, base, 2f))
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