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
 * light-blue horizontal ruling with B5-style line spacing derived from
 * ydpi, and a red vertical margin line.
 *
 * The paper is procedural — no bitmap assets — and draws directly onto the
 * ink canvas in the page's local coordinate space, so it shares the one
 * coordinate space with the ink (rule 1). Views retain their display list
 * between invalidations, so the paper is drawn once and reused while only
 * the live-stroke view is redrawn during touch.
 *
 * [metrics] supplies the display metrics (ydpi drives the ruling spacing,
 * density drives the margin width). [paperColor] is the single paper
 * color constant, defined in [R.color.paper_color] and read from resources
 * by the callers.
 */
class PaperRenderer(
    private val metrics: DisplayMetrics,
    private val paperColor: Int
) {

    /** Light-blue ruling, pre-blended over [paperColor] so its paint is opaque. */
    private val lineColor = blendRulingOverPaper(0x99B3E5FC.toInt(), paperColor)
    /** Red/pink vertical margin line (classic composition-notebook look). */
    private val marginColor = 0xFFEF9A9A.toInt()

    /** Effective dpi: ydpi, falling back to density * 160 when ydpi is 0. */
    private val effectiveYdpi: Float
        get() = if (metrics.ydpi == 0f) metrics.density * 160f else metrics.ydpi

    /** Ruled line spacing in pixels: 7 mm -> px = 7 * ydpi / 25.4. */
    private val lineSpacingPx: Float = ruledLineSpacing(effectiveYdpi)

    /** Distance from the left edge to the margin line (~32 dp). */
    private val marginWidthPx: Float = 32f * metrics.density

    private val fillPaint = Paint().apply { color = paperColor }
    private val linePaint = Paint().apply {
        isAntiAlias = false
        color = lineColor
        strokeWidth = 1f
    }
    private val marginPaint = Paint().apply {
        isAntiAlias = true
        color = marginColor
        strokeWidth = 2f
    }

    /** Reused clip rect for the per-draw culling test (no per-call allocation). */
    private val clipRect = Rect()

    /** Draws the complete paper background onto [canvas]. */
    fun draw(canvas: Canvas, width: Int, height: Int) {
        canvas.drawPaint(fillPaint)
        if (!canvas.getClipBounds(clipRect)) {
            clipRect.set(0, 0, width, height)
        }
        drawRuledLines(canvas, width)
        drawMarginLine(canvas, height)
    }

    /** Draws only ruled lines whose y falls inside [clipRect]; no loop over all lines. */
    private fun drawRuledLines(canvas: Canvas, width: Int) {
        // Lines start one spacing below the top; indices count from 1.
        // Widen the clip by 1 px so a line right at the clip edge is never culled.
        val first = firstLineIndex(clipRect.top.toFloat() - 1f, lineSpacingPx)
        val last = lastLineIndex(clipRect.bottom.toFloat() + 1f, lineSpacingPx)
        if (last < first) return // clip sits between two lines: nothing to draw
        for (i in first..last) {
            // Align y to whole pixels; anti-aliasing is off on [linePaint].
            val y = (i * lineSpacingPx).roundToInt().toFloat()
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
        }
    }

    /** Draws the vertical margin line only when [clipRect] contains its x. */
    private fun drawMarginLine(canvas: Canvas, height: Int) {
        val x = marginWidthPx
        if (x + 1f < clipRect.left.toFloat() || x - 1f > clipRect.right.toFloat()) return
        canvas.drawLine(x, 0f, x, height.toFloat(), marginPaint)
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
