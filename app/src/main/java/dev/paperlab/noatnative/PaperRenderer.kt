package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.DisplayMetrics
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws a notebook-paper background behind the ink: a warm cream fill,
 * saturated blue horizontal ruling pre-blended over the paper, and a red
 * vertical margin line.
 *
 * The paper is procedural — no bitmap assets — and draws directly onto the
 * ink canvas in the page's local coordinate space, so it shares the one
 * coordinate space with the ink (rule 1). Views retain their display list
 * between invalidations, so the paper is drawn once and reused while only
 * the live-stroke view is redrawn during touch.
 *
 * [metrics] supplies the display metrics (ydpi drives the ruling spacing,
 * density drives line thickness and margin position). [paperColor] is the
 * single paper color constant, defined in [R.color.paper_color] and read
 * from resources by the callers.
 *
 * [contentTopPx] (passed to [draw]) is the bottom edge of the toolbar,
 * including the top window inset. Ruling lines and the margin line are only
 * drawn below it; the cream fill still covers the whole canvas. Line indices
 * still count from the top of the page so ruling spacing is unchanged.
 */
class PaperRenderer(
    private val metrics: DisplayMetrics,
    private val paperColor: Int
) {

    // ------------------------------------------------------------------
    // Constants
    // ------------------------------------------------------------------
    /** Ruled-line source colour (more saturated than the final line) blended at 60 % over the paper. */
    private val RULING_SOURCE = 0x995FA4E6.toInt()
    /** Ruled-line colour, pre-blended over [paperColor] so the paint is opaque: about #9CC3E6. */
    private val RULING_COLOR = blendRulingOverPaper(RULING_SOURCE, paperColor)
    /** Ruled-line thickness: 1 dp, rendered at max(2 px, density) rounded to whole pixels. */
    private val RULING_THICKNESS_DP = 1f
    /** Vertical margin line colour: about #E57373. */
    private val MARGIN_COLOR = 0xFFE57373.toInt()
    /** Vertical margin line thickness: 1.5 dp. */
    private val MARGIN_THICKNESS_DP = 1.5f
    /** Distance from the left edge to the margin line (~32 dp). */
    private val MARGIN_WIDTH_DP = 32f

    /** Effective dpi: ydpi, falling back to density * 160 when ydpi is 0. */
    private val effectiveYdpi: Float
        get() = if (metrics.ydpi == 0f) metrics.density * 160f else metrics.ydpi

    /** Ruled line spacing in pixels: 7 mm -> px = 7 * ydpi / 25.4. */
    private val lineSpacingPx: Float = ruledLineSpacing(effectiveYdpi)

    /** Distance from the left edge to the margin line in pixels. */
    private val marginWidthPx: Float = MARGIN_WIDTH_DP * metrics.density

    private val fillPaint = Paint().apply { color = paperColor }
    private val linePaint = Paint().apply {
        isAntiAlias = false
        color = RULING_COLOR
        strokeWidth = max(2f, metrics.density).roundToInt().toFloat()
    }
    private val marginPaint = Paint().apply {
        isAntiAlias = true
        color = MARGIN_COLOR
        strokeWidth = max(1f, (MARGIN_THICKNESS_DP * metrics.density).roundToInt().toFloat())
    }

    /** Reused clip rect for the per-draw culling test (no per-call allocation). */
    private val clipRect = Rect()

    /** Draws the complete paper background onto [canvas]. */
    fun draw(canvas: Canvas, width: Int, height: Int, contentTopPx: Int) {
        canvas.drawPaint(fillPaint)
        if (!canvas.getClipBounds(clipRect)) {
            clipRect.set(0, 0, width, height)
        }
        drawRuledLines(canvas, width, contentTopPx)
        drawMarginLine(canvas, height, contentTopPx)
    }

    /** Draws only ruled lines whose y falls inside [clipRect] and below [contentTopPx]; no loop over all lines. */
    private fun drawRuledLines(canvas: Canvas, width: Int, contentTopPx: Int) {
        // Lines start one spacing below the top; indices count from 1.
        // Only lines at or below the toolbar bottom are drawn.
        // Widen the clip by 1 px so a line right at the clip edge is never culled.
        val top = max(clipRect.top.toFloat(), contentTopPx.toFloat()) - 1f
        val first = firstLineIndex(top, lineSpacingPx)
        val last = lastLineIndex(clipRect.bottom.toFloat() + 1f, lineSpacingPx)
        if (last < first) return // clip sits between two lines: nothing to draw
        for (i in first..last) {
            // Align y to whole pixels; anti-aliasing is off on [linePaint].
            val y = (i * lineSpacingPx).roundToInt().toFloat()
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
        }
    }

    /** Draws the vertical margin line only below [contentTopPx] when [clipRect] contains its x. */
    private fun drawMarginLine(canvas: Canvas, height: Int, contentTopPx: Int) {
        val x = marginWidthPx
        if (x + 1f < clipRect.left.toFloat() || x - 1f > clipRect.right.toFloat()) return
        val top = max(clipRect.top.toFloat(), contentTopPx.toFloat())
        canvas.drawLine(x, top, x, height.toFloat(), marginPaint)
    }
}

/** Ruled line spacing in pixels: px = 7 mm * ydpi / 25.4 mm/in. Pure. */
fun ruledLineSpacing(ydpi: Float): Float = 7f * ydpi / 25.4f

/**
 * Pre-blends semi-transparent [ruling] over opaque [paper] so the result is
 * a fully opaque line color. Pure.
 */
fun blendRulingOverPaper(ruling: Int, paper: Int): Int {
    val alpha = ((ruling shr 24) and 0xFF) / 255f
    val inv = 1f - alpha
    val r = (((ruling shr 16) and 0xFF) * alpha + ((paper shr 16) and 0xFF) * inv).roundToInt()
    val g = (((ruling shr 8) and 0xFF) * alpha + ((paper shr 8) and 0xFF) * inv).roundToInt()
    val b = (((ruling) and 0xFF) * alpha + (paper and 0xFF) * inv).roundToInt()
    return 0xFF shl 24 or (r shl 16) or (g shl 8) or b
}

/**
 * First ruled-line index whose y is at or below [clipTop]. Lines start one
 * spacing below the top, so indices count from 1. Pure.
 */
fun firstLineIndex(clipTop: Float, spacing: Float): Int = max(1, ceil(clipTop / spacing).toInt())

/**
 * Last ruled-line index whose y is at or above [clipBottom]. Pure.
 */
fun lastLineIndex(clipBottom: Float, spacing: Float): Int = floor(clipBottom / spacing).toInt()
