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
