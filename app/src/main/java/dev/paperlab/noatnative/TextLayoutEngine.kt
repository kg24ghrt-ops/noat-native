package dev.paperlab.noatnative

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint

/**
 * The fixed typed-text paint: black ink, [Typeface.DEFAULT] (the system font,
 * whose fallback chain renders Myanmar Unicode and emoji), [TEXT_SIZE_PT].
 *
 * The paint's text size is expressed in PAGE units (12 "px" == 12 pt), the
 * one coordinate space of the app (rule 1). StaticLayout measures against
 * this paint, so wrap decisions and measured widths are screen-independent.
 */
fun textPaint(): TextPaint = TextPaint().apply {
    typeface = Typeface.DEFAULT
    textSize = TEXT_SIZE_PT
    color = Color.BLACK
    isAntiAlias = true
}

/**
 * Computes the wrapped-line layout of a text item ONCE (at commit or load)
 * and retains it on the item: [StaticLayout] is used only to get the line
 * start/end offsets (honouring `\n`), then each line gets its page-space
 * bounds from the retained baseline and [Paint.measureText]. No bitmap
 * caches: only retained line ranges and bounds.
 *
 * Wrapped lines sit exactly on their own rules: line n of an item at
 * [lineIndex] has its baseline at [baselineY] of ruled line `lineIndex + n`.
 */
class TextLayoutEngine(private val paint: TextPaint = textPaint()) {

    private val fontMetrics = Paint.FontMetrics()

    /**
     * Builds the retained [TextLayout] for [text] starting at page x [x] on
     * ruled line [lineIndex]. Wrap width is `PAGE_WIDTH - TEXT_WIDTH_INSET_PT
     * - x`. Lines past the last ruled line are kept (the sheet clip hides
     * them at draw time).
     */
    fun computeLayout(text: String, x: Float, lineIndex: Int): TextLayout {
        paint.getFontMetrics(fontMetrics)
        // StaticLayout's width is in pixels; page units are used as the pixel
        // scale (textSize is in page units too), so wrap decisions and
        // measured widths stay screen-independent. Int overload: the float
        // overload is API 31+ and minSdk is 24.
        val width = (PAGE_WIDTH - TEXT_WIDTH_INSET_PT - x).toInt().coerceAtLeast(1)
        val static = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build()
        val lines = ArrayList<TextLine>(static.lineCount)
        for (i in 0 until static.lineCount) {
            var start = static.getLineStart(i)
            var end = static.getLineEnd(i)
            // Trim trailing line breaks so the retained range measures and
            // draws cleanly (drawText over a '\n' would render garbage).
            while (end > start && (text[end - 1] == '\n' || text[end - 1] == '\r')) {
                end--
            }
            val lineWidth = if (end > start) paint.measureText(text, start, end) else 0f
            val baseline = baselineY(lineIndex + i)
            lines.add(
                TextLine(
                    start,
                    end,
                    TextBounds(
                        x,
                        baseline + fontMetrics.ascent,
                        x + lineWidth,
                        baseline + fontMetrics.descent
                    )
                )
            )
        }
        val total = unionBounds(lines.map { it.bounds })
            ?: TextBounds(x, baselineY(lineIndex), x, baselineY(lineIndex))
        return TextLayout(lines, total)
    }
}
