package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint

/**
 * Draws a notebook-paper background behind the ink: a warm cream fill,
 * light-blue horizontal ruling with B5-style (7 mm) line spacing, and a
 * red vertical margin line.
 *
 * The paper is procedural — no bitmap assets — and draws directly onto the
 * ink canvas in the page's local coordinate space, so it shares the one
 * coordinate space with the ink (rule 1). Views retain their display list
 * between invalidations, so the paper is drawn once and reused while only
 * the live-stroke view is redrawn during touch.
 *
 * [density] scales the line spacing and margin width so the ruling looks the
 * same on ldpi through xxxhdpi screens.
 */
class PaperRenderer(density: Float) {

    /** Warm cream paper base (off-white with a slight warmth, not stark white). */
    private val paperColor = 0xFFF8F1E6.toInt()
    /** Light-blue ruling, semi-transparent so the paper color shows through. */
    private val lineColor = 0x99B3E5FC.toInt()
    /** Red/pink vertical margin line (classic composition-notebook look). */
    private val marginColor = 0xFFEF9A9A.toInt()
    /** Ruled line spacing: 7 mm at density 3.0 (xxhdpi), scaled by density. */
    private val lineSpacingPx: Float
    /** Distance from the left edge to the margin line (~32 dp). */
    private val marginWidthPx: Float

    private val fillPaint = Paint().apply { color = paperColor }
    private val linePaint = Paint().apply {
        isAntiAlias = true
        color = lineColor
        strokeWidth = 1f
    }
    private val marginPaint = Paint().apply {
        isAntiAlias = true
        color = marginColor
        strokeWidth = 2f
    }

    init {
        // 7 mm per line at density 3.0: px = 7 mm * (160 dpi / 25.4 mm/in) * density / 3.
        lineSpacingPx = 7f * density * 160f / 25.4f
        marginWidthPx = 32f * density
    }

    /** Draws the complete paper background onto [canvas]. */
    fun draw(canvas: Canvas, width: Int, height: Int) {
        canvas.drawPaint(fillPaint)
        drawRuledLines(canvas, width, height)
        drawMarginLine(canvas, height)
    }

    private fun drawRuledLines(canvas: Canvas, width: Int, height: Int) {
        var y = lineSpacingPx // start one spacing down from the top edge
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
            y += lineSpacingPx
        }
    }

    private fun drawMarginLine(canvas: Canvas, height: Int) {
        canvas.drawLine(marginWidthPx, 0f, marginWidthPx, height.toFloat(), marginPaint)
    }
}
