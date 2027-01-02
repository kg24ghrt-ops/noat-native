package dev.paperlab.noatnative

/**
 * Page-space geometry of the in-progress text/math draft: the tappable hit
 * bounds and the offset a point maps to. Pure Kotlin, no Android types;
 * [measure] provides page-unit widths (`measure(start, end)` over the draft
 * text) so this file is unit-testable with a fake metric.
 *
 * Retained layouts are computed once per text change by the edit session, so
 * everything here is a cheap lookup on top of them.
 */

/** Horizontal padding around the draft bounds when testing taps (page units). */
private const val DRAFT_HIT_PAD_X: Float = 10f

/** Width of the tappable zone for a blank text draft (page units). */
private const val BLANK_DRAFT_HIT_WIDTH_PT: Float = 24f

/** Vertical padding around the draft bounds when testing taps (page units). */
private const val DRAFT_HIT_PAD_Y: Float = 3f

/**
 * The tappable bounds of [item] in page units, expanded by a small pad so a
 * tap near the text still lands on the draft. For text this is the union of
 * the retained line bounds (synthetic single-line box around the baseline
 * when the draft is blank); for math it is the typeset box (or the measured
 * fallback box for untypable source). Null only when a TEXT layout is missing.
 */
fun draftHitBounds(item: TextItem, measure: (Int, Int) -> Float): TextBounds? {
    val base = baselineY(item.lineIndex)
    val raw = when (item.kind) {
        ItemKind.MATH -> {
            val math = item.mathLayout
            if (math != null) {
                TextBounds(item.x, base - math.height, item.x + math.width, base + math.depth)
            } else {
                TextBounds(item.x, base - TEXT_SIZE_PT, item.x + measure(0, item.text.length), base + BASELINE_LIFT_PT)
            }
        }
        ItemKind.TEXT -> item.layout?.takeIf { it.lines.isNotEmpty() }?.totalBounds
            ?: TextBounds(item.x, base - TEXT_SIZE_PT, item.x + BLANK_DRAFT_HIT_WIDTH_PT, base + BASELINE_LIFT_PT)
    }
    return raw.copy(
        minX = raw.minX - DRAFT_HIT_PAD_X,
        minY = raw.minY - DRAFT_HIT_PAD_Y,
        maxX = raw.maxX + DRAFT_HIT_PAD_X,
        maxY = raw.maxY + DRAFT_HIT_PAD_Y
    )
}

/**
 * The character offset of [item] whose caret position best matches the
 * page-space point (x, y). Text: the retained line ranges hit-tested with
 * [offsetForPoint]. Math: the LaTeX source is treated as one synthetic line
 * (offsets have no typeset meaning, but the ranges let drag-select and
 * tap-collapse work on the source); the math caret marker itself is drawn at
 * the box end regardless of the offset.
 */
fun draftOffsetAtPoint(item: TextItem, measure: (Int, Int) -> Float, x: Float, y: Float): Int {
    val text = item.text
    return when (item.kind) {
        ItemKind.TEXT -> item.layout?.let { offsetForPoint(it.lines, text, measure, x, y) } ?: 0
        ItemKind.MATH -> {
            val base = baselineY(item.lineIndex)
            val math = item.mathLayout
            val width = math?.width ?: measure(0, text.length)
            val top = base - (math?.height ?: TEXT_SIZE_PT)
            val bottom = base + (math?.depth ?: BASELINE_LIFT_PT)
            val line = TextLine(0, text.length, TextBounds(item.x, top, item.x + width, bottom))
            offsetForPoint(listOf(line), text, measure, x, y)
        }
    }
}
