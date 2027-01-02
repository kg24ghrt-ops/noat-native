package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws the notebook-paper background on the B5 sheet: cream fill, blue
 * ruling, red margin. All drawing is in page units; the canvas is expected to
 * already carry the [ViewTransform] (translate + scale + clip to the sheet).
 *
 * The paper is procedural — no bitmap assets — and shares the one page-space
 * coordinate space with the ink (rule 1).
 */
class PaperRenderer(private val paperColor: Int) {

    companion object {
        /** Ruled-line source colour (more saturated than the final line) blended at 60 % over the paper. */
        private const val RULING_SOURCE = 0x995FA4E6.toInt()
    }

    /** Ruled-line colour, pre-blended over [paperColor] so the paint is opaque: about #9CC3E6. */
    private val RULING_COLOR = blendRulingOverPaper(RULING_SOURCE, paperColor)

    /** Vertical margin line colour: about #E57373. */
    private val MARGIN_COLOR = 0xFFE57373.toInt()

    private val fillPaint = Paint().apply { color = paperColor }
    private val linePaint = Paint().apply {
        isAntiAlias = true
        color = RULING_COLOR
        strokeWidth = RULING_LINE_WIDTH_PT
    }
    private val marginPaint = Paint().apply {
        isAntiAlias = true
        color = MARGIN_COLOR
        strokeWidth = MARGIN_LINE_WIDTH_PT
    }

    /** Reused clip rect for the per-draw culling test (no per-call allocation). */
    private val clipRect = Rect()

    /**
     * Draws the complete paper background onto [canvas] (page units). The cream
     * fill uses the paper-grain AGSL shader when [useShaders] (a hardware
     * canvas) and [ShaderSupport.enabled]; the software Bitmap canvas used by
     * PNG export / gallery save can never draw a RuntimeShader, so exports use
     * the plain fill. A shader failure disables shaders process-wide and falls
     * back to the plain fill for the rest of the process.
     */
    fun draw(canvas: Canvas, useShaders: Boolean) {
        if (useShaders && ShaderSupport.enabled && ShaderDecision.ENABLE_SHADERS) {
            try {
                val grain = InkShaders.paperPaint(paperColor)
                if (grain != null) {
                    canvas.drawPaint(grain)
                    drawRuledAndMargin(canvas)
                    return
                }
            } catch (t: Throwable) {
                ShaderSupport.onShaderFailure()
                canvas.drawPaint(fillPaint)
                drawRuledAndMargin(canvas)
                return
            }
        }
        canvas.drawPaint(fillPaint)
        drawRuledAndMargin(canvas)
    }

    /** Draws ruling and the margin line (shared by the grain and plain fill paths). */
    private fun drawRuledAndMargin(canvas: Canvas) {
        if (!canvas.getClipBounds(clipRect)) {
            clipRect.set(0, 0, PAGE_WIDTH.toInt(), PAGE_HEIGHT.toInt())
        }
        drawRuledLines(canvas)
        drawMarginLine(canvas)
    }

    /** Draws only ruled lines whose y falls inside [clipRect]; no loop over all lines. */
    private fun drawRuledLines(canvas: Canvas) {
        // Lines start FIRST_RULED_LINE_INDEX spacings below the top.
        // Widen the clip by 1 px so a line right at the clip edge is never culled.
        val top = max(clipRect.top.toFloat(), 0f) - 1f
        val first = max(FIRST_RULED_LINE_INDEX, firstLineIndex(top, RULING_SPACING_PT))
        val last = lastLineIndex(clipRect.bottom.toFloat() + 1f, RULING_SPACING_PT)
        if (last < first) return // clip sits between two lines: nothing to draw
        for (i in first..last) {
            val y = i * RULING_SPACING_PT
            canvas.drawLine(0f, y, PAGE_WIDTH.toFloat(), y, linePaint)
        }
    }

    /** Draws the vertical margin line only when [clipRect] contains its x. */
    private fun drawMarginLine(canvas: Canvas) {
        val x = MARGIN_X_PT
        if (x + 1f < clipRect.left.toFloat() || x - 1f > clipRect.right.toFloat()) return
        val top = max(clipRect.top.toFloat(), 0f)
        canvas.drawLine(x, top, x, PAGE_HEIGHT.toFloat(), marginPaint)
    }
}

/** Ruled line spacing in page units: pt = 7 mm * 72 / 25.4 mm/in. Pure. */
fun ruledLineSpacingPt(): Float = RULING_SPACING_PT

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
fun firstLineIndex(clipTop: Float, spacing: Float): Int = max(1, kotlin.math.ceil(clipTop / spacing).toInt())

/**
 * Last ruled-line index whose y is at or above [clipBottom]. Pure.
 */
fun lastLineIndex(clipBottom: Float, spacing: Float): Int = kotlin.math.floor(clipBottom / spacing).toInt()
