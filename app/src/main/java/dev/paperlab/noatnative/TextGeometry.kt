package dev.paperlab.noatnative

import kotlin.math.ceil
import kotlin.math.floor
import dev.paperlab.noatnative.math.MathLayout

/**
 * Pure geometry for typed text: ruled-line baselines, tap-to-line mapping,
 * clamps, caret lookup and hit tests. No Android types: fully unit-testable
 * on a plain JVM. All coordinates are page units (B5 PDF points).
 */

/**
 * Last valid ruled-line index for a text baseline: `floor(PAGE_HEIGHT /
 * RULING_SPACING_PT)`. A text item's [TextItem.lineIndex] must be within
 * [FIRST_RULED_LINE_INDEX] .. [lastRuledLineIndex]. Pure.
 */
fun lastRuledLineIndex(): Int = floor(PAGE_HEIGHT / RULING_SPACING_PT).toInt()

/**
 * Y of the baseline of ruled line [lineIndex] in page units: the text rests
 * on the rule, lifted by [BASELINE_LIFT_PT]. Pure.
 */
fun baselineY(lineIndex: Int): Float = lineIndex * RULING_SPACING_PT - BASELINE_LIFT_PT

/**
 * The x of a NEW text item: it depends only on which side of the margin
 * line the tap landed — [TEXT_MARGIN_START_X_PT] for a tap in the margin
 * strip (`tapX < MARGIN_X_PT`), [TEXT_START_X_PT] otherwise (body,
 * including exactly on the line). Pure.
 */
fun newTextX(tapX: Float): Float =
    if (tapX < MARGIN_X_PT) TEXT_MARGIN_START_X_PT else TEXT_START_X_PT

/** Clamps a ruled-line index to the valid range. Pure. */
fun clampLineIndex(lineIndex: Int): Int =
    lineIndex.coerceIn(FIRST_RULED_LINE_INDEX, lastRuledLineIndex())

/**
 * Maps a tap Y (page units) to the ruled line a new text item sits on:
 * `ceil(tapY / RULING_SPACING_PT)`, clamped to the valid range. A tap in the
 * band above a rule line selects that rule. Pure.
 */
fun lineIndexForTap(tapY: Float): Int = clampLineIndex(ceil(tapY / RULING_SPACING_PT).toInt())

/**
 * Looks up which wrapped line (0-based within the item) contains caret
 * offset [sel], and the caret's offset within that line, from the retained
 * line ranges (the engine's newline-trimmed ranges). A caret exactly at the
 * END of a line stays ON that line (offset = the line's visible length) --
 * in particular a caret at the end of a line broken by `\n` does not jump
 * to the next line -- instead of moving to the next line's start. Returns
 * `(0, 0)` for an empty line list; a caret past the text lands on the last
 * line. Pure.
 */
fun caretLineAndOffset(lines: List<TextLine>, sel: Int): Pair<Int, Int> {
    if (lines.isEmpty()) return 0 to 0
    for (n in lines.indices) {
        val line = lines[n]
        if (sel <= line.end) {
            return n to (sel - line.start).coerceIn(0, line.end - line.start)
        }
    }
    val last = lines[lines.size - 1]
    return (lines.size - 1) to (sel - last.start).coerceIn(0, last.end - last.start)
}

/** Union of two [TextBounds]. Pure. */
fun unionBounds(a: TextBounds, b: TextBounds): TextBounds = TextBounds(
    minOf(a.minX, b.minX), minOf(a.minY, b.minY),
    maxOf(a.maxX, b.maxX), maxOf(a.maxY, b.maxY)
)

/** Union of a list of [TextBounds]; null when the list is empty. Pure. */
fun unionBounds(bounds: List<TextBounds>): TextBounds? {
    if (bounds.isEmpty()) return null
    var result = bounds[0]
    for (i in 1 until bounds.size) {
        result = unionBounds(result, bounds[i])
    }
    return result
}

/**
 * Circle-vs-rect hit test: true when the circle at (cx, cy) with radius r
 * touches rect [b] (closest-point clamp, no square root). Pure.
 */
fun circleHitsRect(cx: Float, cy: Float, r: Float, b: TextBounds): Boolean {
    val nearX = cx.coerceIn(b.minX, b.maxX)
    val nearY = cy.coerceIn(b.minY, b.maxY)
    val dx = cx - nearX
    val dy = cy - nearY
    return dx * dx + dy * dy <= r * r
}

/**
 * The ruled lines covered by [item] (inclusive range of line indices):
 * - text: `lineIndex` .. `lineIndex + lineCount - 1` (text extends downward
 *   from its baseline rule);
 * - math: `lineIndex - bandCount + 1` .. `lineIndex` where
 *   `bandCount = ceil((height + depth) / RULING_SPACING_PT)` (the formula box
 *   extends upward from its baseline rule).
 *
 * Pure: requires the item's retained layout ([TextLayout] for text,
 * [MathLayout] for math); without one, the item covers only its own line.
 */
fun coveredLines(item: TextItem): IntRange {
    return when (item.kind) {
        ItemKind.TEXT -> {
            val lines = item.layout?.lines
            if (lines == null || lines.isEmpty()) return item.lineIndex..item.lineIndex
            item.lineIndex..item.lineIndex + lines.size - 1
        }
        ItemKind.MATH -> {
            val math = item.mathLayout
            if (math == null) return item.lineIndex..item.lineIndex
            val bandCount = ceil((math.height + math.depth) / RULING_SPACING_PT).toInt().coerceAtLeast(1)
            (item.lineIndex - bandCount + 1)..item.lineIndex
        }
    }
}

/**
 * True when the eraser circle at (cx, cy) with radius r hits any wrapped
 * line of [item] (per-line bounds). For math items the hit test is the
 * formula box instead. An item without a retained layout never hits. Pure.
 */
fun textItemHitsCircle(item: TextItem, cx: Float, cy: Float, r: Float): Boolean {
    when (item.kind) {
        ItemKind.TEXT -> {
            val layout = item.layout ?: return false
            for (line in layout.lines) {
                if (circleHitsRect(cx, cy, r, line.bounds)) return true
            }
            return false
        }
        ItemKind.MATH -> {
            val math = item.mathLayout ?: return false
            val box = TextBounds(
                item.x,
                baselineY(item.lineIndex) - math.height,
                item.x + math.width,
                baselineY(item.lineIndex) + math.depth
            )
            return circleHitsRect(cx, cy, r, box)
        }
    }
}

/**
 * Topmost-first lookup of the text item on the tapped ruled line
 * ([lineIndexForTap] of tapY) that is on the same side of the margin line
 * as the tap: `tapX < MARGIN_X_PT` matches only items with `x < MARGIN_X_PT`
 * (margin strip), `tapX >= MARGIN_X_PT` matches only items with
 * `x >= MARGIN_X_PT` (body). An item matches when the line lies within its
 * covered lines ([coveredLines]) — wrapped lines for text, upward formula-box
 * bands for math — so a margin note and a body item can share one rule as two
 * separate items, and a math item is tapped on one of the rules it reaches.
 * Later items are drawn on top, so the list is scanned in reverse.
 * Items without a retained layout never match. Returns null when no item
 * matches. Pure.
 */
fun textTapTarget(items: List<TextItem>, tapX: Float, tapY: Float): TextItem? {
    val line = lineIndexForTap(tapY)
    val marginSide = tapX < MARGIN_X_PT
    for (i in items.indices.reversed()) {
        val item = items[i]
        if (marginSide != (item.x < MARGIN_X_PT)) continue
        val geometry = when (item.kind) {
            ItemKind.TEXT -> item.layout
            ItemKind.MATH -> item.mathLayout
        }
        if (geometry == null) continue
        if (line in coveredLines(item)) return item
    }
    return null
}