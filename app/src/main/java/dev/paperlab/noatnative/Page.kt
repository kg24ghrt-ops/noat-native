package dev.paperlab.noatnative

/**
 * Fixed B5 sheet in page space (PDF points, 1/72 in). Every drawing and
 * hit-testing value lives in page units: nothing here depends on screen px,
 * density, or ydpi.
 */

/** B5 sheet width in page units (499 pt = 499/72 in). */
const val PAGE_WIDTH: Float = 499f

/** B5 sheet height in page units (709 pt = 709/72 in). */
const val PAGE_HEIGHT: Float = 709f

/** Ruling line spacing: 7 mm = 7 * 72 / 25.4 pt ≈ 19.84 pt. */
const val RULING_SPACING_PT: Float = 7f * 72f / 25.4f

/** Ruling line width in page units (about 0.6 pt). */
const val RULING_LINE_WIDTH_PT: Float = 0.6f

/** Distance from the left edge to the margin line (31 pt). */
const val MARGIN_X_PT: Float = 31f

/** Margin line width in page units (about 0.9 pt). */
const val MARGIN_LINE_WIDTH_PT: Float = 0.9f

/** First ruled line index: lines start 2 spacings below the top of the sheet. */
const val FIRST_RULED_LINE_INDEX: Int = 2

/** Pen stroke width in page units (1.0 pt). */
const val PEN_WIDTH_PT: Float = 1f

/** Typed-text size in page units (12 pt). Fixed style: black ink, Typeface.DEFAULT. */
const val TEXT_SIZE_PT: Float = 12f

/**
 * Baseline lift above the ruled line in page units (about 2.5 pt): the
 * baseline of ruled line i sits at `i * RULING_SPACING_PT - BASELINE_LIFT_PT`,
 * so the written text rests on the rule.
 */
const val BASELINE_LIFT_PT: Float = 2.5f

/**
 * Left edge of body text in page units: just inside the margin line,
 * `MARGIN_X_PT + 4` (about 35 pt).
 */
const val TEXT_START_X_PT: Float = MARGIN_X_PT + 4f

/** Left edge of a margin-strip text item in page units. */
const val TEXT_MARGIN_START_X_PT: Float = 6f

/**
 * Right inset of the text area in page units: a text item at x wraps at
 * width `PAGE_WIDTH - TEXT_WIDTH_INSET_PT - x`.
 */
const val TEXT_WIDTH_INSET_PT: Float = 8f

/**
 * Maximum characters of one text item accepted from the keyboard
 * ([TextInputView] installs an `InputFilter.LengthFilter` with it). Worst
 * case 4 UTF-8 bytes per char -> 16_000 bytes, safely under
 * [PageFile.MAX_TEXT_BYTES] (20_000), so a committed item can never exceed
 * the on-disk limit.
 */
const val MAX_TEXT_CHARS: Int = 4000

/** Maximum LaTeX source characters of one math item (input filter). Worst
 * case 4 UTF-8 bytes per char -> 4_000 bytes, safely under
 * [PageFile.MAX_TEXT_BYTES] (20_000). */
const val MAX_MATH_CHARS: Int = 1000

/** Ramer–Douglas–Peucker simplification tolerance in page units (0.2 pt). */
const val SIMPLIFY_TOLERANCE_PT: Float = 0.2f

/** Maximum chunk extent in page units (120 pt). */
const val CHUNK_MAX_EXTENT_PT: Float = 120f

/** PNG export resolution in DPI. */
const val EXPORT_DPI: Int = 200

/** Size of the full-page PNG export at [EXPORT_DPI]. */
data class ExportSize(val widthPx: Int, val heightPx: Int)

/** Size of the full-page PNG export at [dpi] (pure, unit-tested). */
fun exportSize(dpi: Int = EXPORT_DPI): ExportSize {
    return ExportSize(
        kotlin.math.round(PAGE_WIDTH * dpi / 72f).toInt(),
        kotlin.math.round(PAGE_HEIGHT * dpi / 72f).toInt()
    )
}

/**
 * Converts a DP value to page units at [density] and [scale] (screen px per
 * page unit). Used for the eraser radius so it stays about 10 dp on screen
 * regardless of zoom level.
 */
fun dpToPageUnits(dp: Float, density: Float, scale: Float): Float {
    return dp * density / scale
}
