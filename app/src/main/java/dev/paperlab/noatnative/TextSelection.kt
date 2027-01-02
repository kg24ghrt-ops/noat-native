package dev.paperlab.noatnative

/**
 * Page-space selection geometry for the in-progress text/math draft. Pure
 * Kotlin (no Android types): every measurement goes through the [measure]
 * lambda — `measure(start, end)` returns the width of `text[start, end)` in
 * page units — so the whole file is unit-testable on a plain JVM. The
 * production caller ([TextEditController]) passes one backed by the shared
 * typed-text [TextPaint]; unit tests pass a fake monospace metric.
 *
 * Retained line ranges and bounds come from [TextLayout] (computed once per
 * text change); nothing here caches or measures eagerly.
 */

/**
 * Half-open character range `[start, end)` within one item's text.
 * [start] >= [end] never produced; use [isEmpty] instead of guessing.
 */
data class OffsetRange(val start: Int, val end: Int) {
    val isEmpty: Boolean get() = start >= end
}

/**
 * The char offset (in `[0, text.length]`) whose caret position best matches
 * the page-space point (x, y). Picks the line nearest to [y] (distance to the
 * line's vertical interval; between lines the nearer one wins), then the
 * offset within that line whose midpoint crossing is closest to [x] — the
 * same rule as a mouse/touch text hit test. Returns 0 for an empty layout.
 */
fun offsetForPoint(
    lines: List<TextLine>,
    text: String,
    measure: (Int, Int) -> Float,
    x: Float,
    y: Float
): Int {
    if (lines.isEmpty()) return 0
    val line = lines.minByOrNull { verticalDistance(it.bounds, y) }!!
    val target = x - line.bounds.minX
    if (target <= 0f) return line.start
    var prevWidth = 0f
    for (i in line.start until line.end) {
        val width = measure(line.start, i + 1)
        val mid = (prevWidth + width) / 2f
        if (target <= mid) return i
        prevWidth = width
    }
    return line.end
}

/** Distance from [y] to the vertical interval [bounds]; 0 when inside it. */
private fun verticalDistance(bounds: TextBounds, y: Float): Float =
    if (y < bounds.minY) bounds.minY - y else if (y > bounds.maxY) y - bounds.maxY else 0f

/**
 * Highlight rectangles for the selection `[selStart, selEnd)`: one [TextBounds]
 * per wrapped line it overlaps, in line order. Empty list when the selection
 * is empty or outside the text. Rects use the retained line bounds (ascent to
 * descent), so a zoom needs no relayout.
 */
fun selectionRects(
    lines: List<TextLine>,
    selStart: Int,
    selEnd: Int,
    measure: (Int, Int) -> Float
): List<TextBounds> {
    if (selStart >= selEnd) return emptyList()
    val rects = ArrayList<TextBounds>(lines.size)
    for (line in lines) {
        val from = maxOf(selStart, line.start)
        val to = minOf(selEnd, line.end)
        if (from >= to) continue
        val x1 = line.bounds.minX + (if (from > line.start) measure(line.start, from) else 0f)
        val x2 = line.bounds.minX + measure(line.start, to)
        rects += TextBounds(x1, line.bounds.minY, x2, line.bounds.maxY)
    }
    return rects
}

/**
 * The word range around [offset]: letters, digits and `_` (LaTeX command
 * names need both letters and `_`). Returns a collapsed range at the clamped
 * offset when the caret is on a non-word character. An offset at a word
 * boundary selects the word to its left (caret after the last word char),
 * matching platform text-selection behavior.
 */
fun wordRangeAt(text: String, offset: Int): OffsetRange {
    if (text.isEmpty()) return OffsetRange(0, 0)
    val caret = offset.coerceIn(0, text.length)
    val start = if (caret > 0 && isWordChar(text[caret - 1])) {
        var s = caret - 1
        while (s > 0 && isWordChar(text[s - 1])) s--
        s
    } else if (caret < text.length && isWordChar(text[caret])) {
        var s = caret
        while (s > 0 && isWordChar(text[s - 1])) s--
        s
    } else {
        return OffsetRange(caret, caret)
    }
    var end = caret
    while (end < text.length && isWordChar(text[end])) end++
    return OffsetRange(start, end)
}

/** True for letters, digits and `_` — the characters of an identifier or LaTeX command name. */
fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
