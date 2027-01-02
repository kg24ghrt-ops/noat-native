package dev.paperlab.noatnative.math

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import dev.paperlab.noatnative.R

/**
 * A single palette button. Draws [entry.previewLatex] through [MathEngine.draw]
 * centred on the canvas. The typeset box is scaled so a single-line preview is
 * about [PREVIEW_TARGET_HEIGHT_DP] tall and shrinks (uniformly) when the box is
 * wider or taller than the button's content area, so nothing is clipped. The
 * canvas is never scaled up beyond [MAX_SCALE] times the base size.
 *
 * On layout failure falls back to a short plain label. No bitmap cache: the
 * retained [MathLayout] is drawn directly every frame.
 *
 * Buttons are non-focusable so they never take focus from the hidden input
 * and the keyboard stays up.
 */
class MathPaletteButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val entry: MathPaletteEntry,
    private val mathEngine: MathEngine
) : View(context, attrs, defStyleAttr) {

    companion object {
        /** Target height of a single-line preview, in dp. */
        const val PREVIEW_TARGET_HEIGHT_DP: Float = 18f
        /** Minimum width in dp. */
        const val MIN_WIDTH_DP: Float = 44f
        /** Maximum width in dp (wide entries such as matrices and column layouts). */
        const val MAX_WIDTH_DP: Float = 88f
        /** Minimum height in dp. */
        const val MIN_HEIGHT_DP: Float = 40f
        /** The canvas is never scaled up beyond this multiple of the base size. */
        const val MAX_SCALE: Float = 1.6f
    }

    private val density: Float = context.resources.displayMetrics.density
    private val minWidthPx: Int = (MIN_WIDTH_DP * density + 0.5f).toInt()
    private val maxWidthPx: Int = (MAX_WIDTH_DP * density + 0.5f).toInt()
    private val minHeightPx: Int = (MIN_HEIGHT_DP * density + 0.5f).toInt()
    private val defaultWidthPx: Int = (60f * density + 0.5f).toInt()

    /** Retained typeset preview layout, created lazily via [tryLayout]. */
    private var mathLayout: MathLayout? = null
    /** True once a layout attempt has been made (success or failure). */
    private var layoutAttempted: Boolean = false
    /** True when the preview LaTeX could not be typeset. */
    private var layoutFailed: Boolean = false

    /** Paint for the fallback label. Colour resolved from the theme attribute
     *  colorOnSurface (themed context), not a hard-coded colour. */
    private val labelPaint = Paint().apply {
        color = MaterialColors.getColor(
            this@MathPaletteButton,
            com.google.android.material.R.attr.colorOnSurface
        )
        textSize = 12f * density
        isAntiAlias = true
    }

    init {
        isFocusable = false
        isFocusableInTouchMode = false
        // Rounded tonal background (colorSurfaceContainerHighest, 12dp radius)
        // with a ripple foreground: themed, no hard-coded chrome colour.
        setBackgroundResource(R.drawable.palette_button_bg)
        setMinimumWidth(minWidthPx)
        setMinimumHeight(minHeightPx)
    }

    /**
     * Attempts to typeset [entry.previewLatex] into a retained [MathLayout].
     * Main thread only, after [MathEngine.isReady]. Safe to call more than
     * once; only the first attempt typesets.
     */
    fun tryLayout() {
        if (layoutAttempted || !mathEngine.isReady) return
        layoutAttempted = true
        mathLayout = mathEngine.layout(entry.previewLatex)
        if (mathLayout == null) layoutFailed = true
        requestLayout()
        invalidate()
    }

    /** Retries the layout (used when the engine becomes ready after a first failed attempt). */
    fun retryLayout() {
        layoutAttempted = false
        layoutFailed = false
        mathLayout = null
        tryLayout()
    }

    /** Scale to draw the typeset box at target height, shrinking to fit width, capped at [MAX_SCALE]. */
    private fun computeScale(): Float {
        val layout = mathLayout ?: return 1f
        val boxHeight = layout.height + layout.depth
        var scale = if (boxHeight > 0) (PREVIEW_TARGET_HEIGHT_DP * density) / boxHeight else 1f
        // Shrink uniformly so the box is not clipped horizontally.
        val pad = 8f * density
        val innerWidth = width - pad
        if (layout.width > 0 && innerWidth > 0) {
            scale = kotlin.math.min(scale, innerWidth / layout.width)
        }
        // Never scale up beyond MAX_SCALE times the base size.
        return scale.coerceAtMost(MAX_SCALE).coerceAtLeast(0.01f)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val desiredW = mathLayout?.let { layout ->
            val scale = computeScale()
            (layout.width * scale + 8f * density + 2f).coerceIn(minWidthPx.toFloat(), maxWidthPx.toFloat()).toInt()
        } ?: defaultWidthPx
        val desiredH = minHeightPx
        val w = resolveSizeAndState(desiredW.coerceIn(minWidthPx, maxWidthPx), widthSpec, 0)
        val h = resolveSizeAndState(desiredH, heightSpec, 0)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (layoutFailed || mathLayout == null) {
            drawFallback(canvas)
            return
        }
        val layout = mathLayout!!
        val icon = layout.icon ?: return

        val scale = computeScale()
        val cx = width / 2f
        val cy = height / 2f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        // Origin is now the button centre. Centre the typeset box at the origin:
        // left edge at -width/2, baseline so the box's vertical centre is at 0.
        val x = -layout.width / 2f
        val baselineY = (layout.height - layout.depth) / 2f
        mathEngine.draw(canvas, layout, x, baselineY)
        canvas.restore()
    }

    /** Draws the accessibility label centred when the preview cannot be typeset. */
    private fun drawFallback(canvas: Canvas) {
        val text = entry.accessibilityLabel
        val textWidth = labelPaint.measureText(text)
        val x = (width - textWidth) / 2f
        val fm = Paint.FontMetrics()
        labelPaint.getFontMetrics(fm)
        val y = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, x, y, labelPaint)
    }
}
