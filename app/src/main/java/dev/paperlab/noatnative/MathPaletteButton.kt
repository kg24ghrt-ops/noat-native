package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * A single palette button. Draws [entry.previewLatex] through [MathEngine.draw]
 * centred on the canvas at [PREVIEW_SIZE_PT], smaller than [MATH_SIZE_PT].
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
        /** Preview size in page units, smaller than [MATH_SIZE_PT] (14 pt). */
        const val PREVIEW_SIZE_PT: Float = 10f
        /** Minimum width in dp. */
        const val MIN_WIDTH_DP: Float = 44f
        /** Minimum height in dp. */
        const val MIN_HEIGHT_DP: Float = 40f
    }

    private val density: Float = context.resources.displayMetrics.density
    private val minWidthPx: Int = (MIN_WIDTH_DP * density + 0.5f).toInt()
    private val minHeightPx: Int = (MIN_HEIGHT_DP * density + 0.5f).toInt()

    /** Retained typeset preview layout, created lazily via [tryLayout]. */
    private var mathLayout: MathLayout? = null
    /** True once a layout attempt has been made (success or failure). */
    private var layoutAttempted: Boolean = false
    /** True when the preview LaTeX could not be typeset. */
    private var layoutFailed: Boolean = false

    /** Reused across draws; its canvas is set per call. Created lazily. */
    private val g2 by lazy { ru.noties.jlatexmath.awt.AndroidGraphics2D() }

    /** Paint for the fallback label. */
    private val labelPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.ink_dark)
        textSize = 12f * density
        isAntiAlias = true
    }

    init {
        isFocusable = false
        isFocusableInTouchMode = false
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
        invalidate()
    }

    /** Retries the layout (used when the engine becomes ready after a first failed attempt). */
    fun retryLayout() {
        layoutAttempted = false
        layoutFailed = false
        mathLayout = null
        tryLayout()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (layoutFailed || mathLayout == null) {
            drawFallback(canvas)
            return
        }
        val layout = mathLayout!!
        val icon = layout.icon ?: return
        // Centre the icon horizontally.
        val x = (width - layout.width) / 2f
        // Centre the icon vertically: baseline so the icon's top-to-bottom
        // extent is centred in the view.
        val baselineY = height / 2f + (layout.height - layout.depth) / 2f
        mathEngine.draw(canvas, layout, x, baselineY)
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
