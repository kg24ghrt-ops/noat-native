package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathLayout

/**
 * An in-progress text edit drawn as a draft: it is NEVER in the store and
 * NEVER in history. While a draft is shown, the committed item being edited
 * ([hiddenOriginal]) is not drawn; the draft itself is drawn by the same
 * canvas path as committed text — wrapped lines for text ([TextLayout] +
 * [TextPaint.measureText] caret) or the typeset formula box for math
 * ([MathEngine.draw] with a small marker at the end of the box) — so zooming
 * needs no relayout.
 *
 * [selectionStart]/[selectionEnd] is the current selection within
 * [item].text; when it is collapsed the caret is drawn instead of a
 * highlight. A non-empty selection highlights each covered line (the whole
 * formula box for math). Export never sees a draft, so the highlight is
 * on-screen only.
 */
class DraftState(
    /** The draft item with its retained (recomputed-on-change) layout. */
    val item: TextItem,
    /** Caret offset within [item.text] (the EditText's selectionEnd). */
    val caretIndex: Int,
    /** The committed item being edited, hidden while the draft is shown. */
    val hiddenOriginal: TextItem?,
    /** Selection start within [item.text] (<= [selectionEnd]). */
    val selectionStart: Int = caretIndex,
    /** Selection end within [item.text] (>= [selectionStart]). */
    val selectionEnd: Int = caretIndex
) {
    /** True when the selection covers at least one character. */
    val hasSelection: Boolean get() = selectionEnd > selectionStart
}

/**
 * Draws the complete page content through ONE shared path used by both the
 * on-screen [InkCanvasView.onDraw] and the PNG export
 * ([InkCanvasView.renderPageBitmap]), so screen and export cannot diverge.
 *
 * Draw order: paper, committed text, strokes (ink over typed text), then —
 * screen only — the draft and its caret. The canvas is expected to already
 * carry the [ViewTransform] (translate + scale + clip to the sheet); all
 * drawing is in page units. No bitmap caches anywhere.
 *
 * [useShaders] gates the AGSL grain (paper fill and finished strokes). The
 * on-screen hardware canvas passes true; the software Bitmap canvas used by
 * PNG export / gallery save can never draw a RuntimeShader, so exports pass
 * false and look exactly like 1.14.1.
 */
class PageContent(
    paperColor: Int,
    /** The math engine used to paint math drafts (the only place that touches the math library). */
    private val mathEngine: MathEngine
) {

    /** Renders the notebook-paper background (cream fill, blue ruling, red margin). */
    private val paperRenderer = PaperRenderer(paperColor)

    /** Fixed typed-text paint (black ink, system font, 12 pt), shared with the renderer. */
    private val textPaint = textPaint()

    /** Caret paint: a simple 1 pt line at the caret offset (text and math drafts). */
    private val caretPaint = Paint().apply {
        color = Color.BLACK
        strokeWidth = 1f
        isAntiAlias = true
    }

    /**
     * Selection highlight: a translucent fixed-tint fill (same blue for all
     * sheets; the page/ink are theme-independent and so is the selection).
     */
    private val selectionPaint = Paint().apply {
        color = Color.argb(64, 67, 70, 229)
        style = Paint.Style.FILL
    }

    /**
     * Draws paper, committed text (hiding [draft]'s original when a draft is
     * shown), strokes, and — when [draft] is not null — the draft text/math
     * and caret. Export passes `draft = null`, so no draft or caret is
     * exported.
     */
    fun drawContent(canvas: Canvas, renderer: StrokeRenderer, draft: DraftState?, useShaders: Boolean) {
        paperRenderer.draw(canvas, useShaders)
        renderer.drawText(canvas, draft?.hiddenOriginal)
        renderer.drawFinished(canvas)
        if (draft != null) drawDraft(canvas, draft)
    }

    /** Draws the draft: wrapped text lines on their own rules, or the typeset
     * math formula box at its baseline with a marker at the box's end. A math
     * item that is not laid out yet (engine not ready) or whose source is
     * invalid draws as its plain source text, so the draft is never invisible. */
    private fun drawDraft(canvas: Canvas, draft: DraftState) {
        val item = draft.item
        val base = baselineY(item.lineIndex)
        if (item.kind == ItemKind.MATH) {
            val math = item.mathLayout
            if (math == null || math.isFallback) {
                if (draft.hasSelection) {
                    canvas.drawRect(item.x, base - TEXT_SIZE_PT, item.x + textPaint.measureText(item.text), base + BASELINE_LIFT_PT, selectionPaint)
                }
                canvas.drawText(item.text, item.x, base, textPaint)
                if (!draft.hasSelection) {
                    val caretX = item.x + textPaint.measureText(item.text)
                    canvas.drawLine(caretX, base - TEXT_SIZE_PT, caretX, base + BASELINE_LIFT_PT, caretPaint)
                }
                return
            }
            if (draft.hasSelection) {
                canvas.drawRect(item.x, base - math.height, item.x + math.width, base + math.depth, selectionPaint)
            }
            mathEngine.draw(canvas, math, item.x, base)
            if (!draft.hasSelection) drawMathMarker(canvas, item, math)
            return
        }
        val layout = item.layout ?: return
        if (draft.hasSelection) {
            for (rect in selectionRects(layout.lines, draft.selectionStart, draft.selectionEnd) { s, e ->
                textPaint.measureText(item.text, s, e)
            }) {
                canvas.drawRect(rect.minX, rect.minY, rect.maxX, rect.maxY, selectionPaint)
            }
        }
        for ((n, line) in layout.lines.withIndex()) {
            if (line.end <= line.start) continue
            canvas.drawText(item.text, line.start, line.end, item.x, baselineY(item.lineIndex + n), textPaint)
        }
        if (!draft.hasSelection) drawCaret(canvas, item, layout, draft.caretIndex)
    }

    /** Math draft caret: a small vertical marker at the end of the formula box. */
    private fun drawMathMarker(canvas: Canvas, item: TextItem, math: MathLayout) {
        val caretX = item.x + math.width
        val baseline = baselineY(item.lineIndex)
        canvas.drawLine(caretX, baseline - math.height, caretX, baseline + math.depth, caretPaint)
    }

    /**
     * Draws the caret as a simple vertical line at selectionEnd: the line is
     * found from the retained line ranges and its x offset from
     * [TextPaint.measureText] of the line prefix, so no relayout is needed
     * when the view zooms or pans.
     */
    private fun drawCaret(canvas: Canvas, item: TextItem, layout: TextLayout, caretIndex: Int) {
        if (layout.lines.isEmpty()) return
        val (lineN, offsetInLine) = caretLineAndOffset(layout.lines, caretIndex)
        val line = layout.lines[lineN]
        val caretOffset = (line.start + offsetInLine).coerceIn(line.start, line.end)
        val prefixWidth =
            if (caretOffset > line.start) textPaint.measureText(item.text, line.start, caretOffset) else 0f
        val caretX = item.x + prefixWidth
        val baseline = baselineY(item.lineIndex + lineN)
        canvas.drawLine(caretX, baseline - TEXT_SIZE_PT, caretX, baseline + BASELINE_LIFT_PT, caretPaint)
    }
}