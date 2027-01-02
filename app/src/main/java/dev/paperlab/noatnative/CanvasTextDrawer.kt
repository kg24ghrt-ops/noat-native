package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Rect
import android.text.TextPaint
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathLayout

/**
 * Draws committed text and math items through the one shared canvas path, and lays out math
 * items once the math engine is ready. Extracted from [CanvasStrokeRenderer] so that file stays
 * focused on strokes. No bitmap caches: text draws from retained wrapped-line layouts, math draws
 * its retained typeset box, and unlayable math draws as plain source text from a synthetic
 * fallback box.
 *
 * [typedPaint] is null only in unit tests (android.graphics.TextPaint is not on the unit-test
 * classpath); the production caller ([CanvasStrokeRenderer]) passes a real [textPaint]. The pure
 * methods ([needsMathLayout], [fallbackMathLayout]) do not touch it.
 */
class CanvasTextDrawer(
    private val mathEngine: MathEngine,
    private val typedPaint: TextPaint? = null
) {
    /** Computes retained wrapped-line layouts once at commit/load; no bitmap caches (lazy so a
     * null paint in unit tests never triggers TextPaint construction). */
    private val layoutEngine by lazy { TextLayoutEngine(typedPaint ?: textPaint()) }

    /** Computes the retained wrapped-line layout of a text item once (commit/load). */
    fun computeTextLayout(text: String, x: Float, lineIndex: Int): TextLayout =
        layoutEngine.computeLayout(text, x, lineIndex)

    /** True when [item] is math whose box still needs (re)layout: null layout or a fallback box. */
    fun needsMathLayout(item: TextItem): Boolean =
        item.kind == ItemKind.MATH && (item.mathLayout == null || item.mathLayout?.isFallback == true)

    /**
     * Lays out every math item in [items] whose box is missing or a fallback box, once the
     * engine is ready. Items whose source does not parse keep a fallback box and draw as plain
     * source text. Main thread only, after [MathEngine.isReady].
     */
    fun layoutMathItems(items: List<TextItem>) {
        if (!mathEngine.isReady) return
        for (item in items) {
            if (item.kind == ItemKind.MATH && needsMathLayout(item)) {
                item.mathLayout = mathEngine.layout(item.text)
                    ?: fallbackMathLayout(item.text, typedPaint!!.measureText(item.text))
            }
        }
    }

    /**
     * Builds a synthetic fallback box for math source that cannot be typeset (invalid LaTeX or
     * the engine not yet ready): [width] from the source text measured with [typedPaint] at the
     * call site, height [TEXT_SIZE_PT], depth [BASELINE_LIFT_PT], [isFallback] = true. It gives
     * the item real bounds for tap targeting, erasing and culling while it draws as plain source
     * text. Pure in [width].
     */
    fun fallbackMathLayout(text: String, width: Float): MathLayout =
        MathLayout(width, TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)

    /**
     * Draws the committed text and math items on [canvas] (page units; the canvas already carries
     * the view transform). Items pending erase are hidden; [hidden] (the item being edited, drawn
     * as a draft instead) is skipped. Math items are painted through [MathEngine.draw]; a math
     * item with no box or a fallback box draws as its plain source text so it is never invisible.
     * Items whose bounds do not intersect [clip] are culled, like strokes.
     */
    fun drawText(canvas: Canvas, items: List<TextItem>, hidden: TextItem?, pendingEraseTexts: List<TextItem>, clip: Rect) {
        for (item in items) {
            if (item === hidden) continue
            if (item in pendingEraseTexts) continue
            when (item.kind) {
                ItemKind.TEXT -> {
                    val layout = item.layout ?: continue
                    if (!intersectsText(clip, layout.totalBounds)) continue
                    val text = item.text
                    for ((n, line) in layout.lines.withIndex()) {
                        if (line.end <= line.start) continue
                        canvas.drawText(text, line.start, line.end, item.x, baselineY(item.lineIndex + n), typedPaint!!)
                    }
                }
                ItemKind.MATH -> {
                    val math = item.mathLayout
                    val bounds = mathBounds(item, math)
                    if (!intersectsText(clip, bounds)) continue
                    if (math == null || math.isFallback) {
                        canvas.drawText(item.text, item.x, baselineY(item.lineIndex), typedPaint!!)
                    } else {
                        mathEngine.draw(canvas, math, item.x, baselineY(item.lineIndex))
                    }
                }
            }
        }
    }

    /** Retained bounds of [item]'s math box (fallback metrics when the box is missing/fallback). */
    private fun mathBounds(item: TextItem, math: MathLayout?): TextBounds {
        val base = baselineY(item.lineIndex)
        val height = math?.height ?: TEXT_SIZE_PT
        val depth = math?.depth ?: BASELINE_LIFT_PT
        val width = math?.width ?: typedPaint!!.measureText(item.text)
        return TextBounds(item.x, base - height, item.x + width, base + depth)
    }

    /** True when [clip] (a [Rect]) and retained text [bounds] overlap. No allocation. */
    fun intersectsText(clip: Rect, bounds: TextBounds): Boolean {
        return bounds.minX < clip.right.toFloat()
            && bounds.maxX > clip.left.toFloat()
            && bounds.minY < clip.bottom.toFloat()
            && bounds.maxY > clip.top.toFloat()
    }
}
