package dev.paperlab.noatnative

import kotlin.math.ceil
import kotlin.math.floor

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
 * Clamps the x of a NEW text item to `[TEXT_MIN_X_PT, PAGE_WIDTH -
 * TEXT_X_RIGHT_RESERVE_PT]`. Pure.
 */
fun clampTextX(x: Float): Float = x.coerceIn(TEXT_MIN_X_PT, PAGE_WIDTH - TEXT_X_RIGHT_RESERVE_PT)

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
 * True when the eraser circle at (cx, cy) with radius r hits any wrapped
 * line of [item] (per-line bounds). An item without a retained layout never
 * hits. Pure.
 */
fun textItemHitsCircle(item: TextItem, cx: Float, cy: Float, r: Float): Boolean {
    val layout = item.layout ?: return false
    for (line in layout.lines) {
        if (circleHitsRect(cx, cy, r, line.bounds)) return true
    }
    return false
}

/** Expansion applied to an item's bounds when testing a TEXT-tool tap. */
const val TEXT_TAP_EXPAND_PT: Float = 6f

/**
 * Topmost-first lookup of the text item whose bounds (expanded by
 * [TEXT_TAP_EXPAND_PT] on all sides) contains the tap point (page units).
 * Later items are drawn on top, so the list is scanned in reverse. Returns
 * null when no item contains the tap. Pure.
 */
fun textTapTarget(items: List<TextItem>, x: Float, y: Float): TextItem? {
    for (i in items.indices.reversed()) {
        val item = items[i]
        val b = item.layout?.totalBounds ?: continue
        if (x >= b.minX - TEXT_TAP_EXPAND_PT && x <= b.maxX + TEXT_TAP_EXPAND_PT &&
            y >= b.minY - TEXT_TAP_EXPAND_PT && y <= b.maxY + TEXT_TAP_EXPAND_PT
        ) {
            return item
        }
    }
    return null
}