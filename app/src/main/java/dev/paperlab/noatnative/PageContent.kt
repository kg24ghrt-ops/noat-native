package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * An in-progress text edit drawn as a draft: it is NEVER in the store and
 * NEVER in history. While a draft is shown, the committed item being edited
 * ([hiddenOriginal]) is not drawn; the draft itself is drawn by the same
 * canvas path as committed text, with a simple caret line at [caretIndex]
 * (selectionEnd) computed from the retained lines + [TextPaint.measureText],
 * so zooming needs no relayout.
 */
class DraftState(
    /** The draft item with its retained (recomputed-on-change) layout. */
    val item: TextItem,
    /** Caret offset within [item.text] (the EditText's selectionEnd). */
    val caretIndex: Int,
    /** The committed item being edited, hidden while the draft is shown. */
    val hiddenOriginal: TextItem?
)

/**
 * Draws the complete page content through ONE shared path used by both the
 * on-screen [InkCanvasView.onDraw] and the PNG export
 * ([InkCanvasView.renderPageBitmap]), so screen and export cannot diverge.
 *
 * Draw order: paper, committed text, strokes (ink over typed text), then —
 * screen only — the draft and its caret. The canvas is expected to already
 * carry the [ViewTransform] (translate + scale + clip to the sheet); all
 * drawing is in page units. No bitmap caches anywhere.
 */
class PageContent(paperColor: Int) {

    /** Renders the notebook-paper background (cream fill, blue ruling, red margin). */
    private val paperRenderer = PaperRenderer(paperColor)

    /** Fixed typed-text paint (black ink, system font, 12 pt), shared with the renderer. */
    private val textPaint = textPaint()

    /** Caret paint: a simple 1 pt line at the caret offset. */
    private val caretPaint = Paint().apply {
        color = Color.BLACK
        strokeWidth = 1f
        isAntiAlias = true
    }

    /**
     * Draws paper, committed text (hiding [draft]'s original when a draft is
     * shown), strokes, and — when [draft] is not null — the draft text and
     * caret. Export passes `draft = null`, so no draft or caret is exported.
     */
    fun drawContent(canvas: Canvas, renderer: StrokeRenderer, draft: DraftState?) {
        paperRenderer.draw(canvas)
        renderer.drawText(canvas, draft?.hiddenOriginal)
        renderer.drawFinished(canvas)
        if (draft != null) drawDraft(canvas, draft)
    }

    /** Draws the draft's wrapped lines on their own rules, exactly like committed text. */
    private fun drawDraft(canvas: Canvas, draft: DraftState) {
        val item = draft.item
        val layout = item.layout ?: return
        for ((n, line) in layout.lines.withIndex()) {
            if (line.end <= line.start) continue
            canvas.drawText(item.text, line.start, line.end, item.x, baselineY(item.lineIndex + n), textPaint)
        }
        drawCaret(canvas, item, layout, draft.caretIndex)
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