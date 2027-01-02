package dev.paperlab.noatnative.math

/**
 * One template inserted into a math draft at the caret: [insertText] is pasted
 * at the caret of the input proxy and the caret is placed [cursorBack]
 * characters back from the end of the inserted text — typically inside the
 * first braces (e.g. `\frac{}{}` leaves the caret between the braces).
 * Pure: no Android types, unit-testable on a plain JVM.
 */
data class MathTemplate(
    val label: String,
    val insertText: String,
    /** Characters to move the caret back from the end of [insertText] (>= 0, <= insertText.length). */
    val cursorBack: Int
)

/**
 * The math helper row templates, in display order. Pure.
 */
object MathTemplates {
    val all: List<MathTemplate> = listOf(
        // cursorBack = insertText.length - offsetOfFirstBraceContents, so the
        // caret lands inside the first braces.
        MathTemplate("\\frac{}{}", "\\frac{}{}", 3),
        MathTemplate("^{}", "^{}", 1),
        MathTemplate("_{}", "_{}", 1),
        MathTemplate("\\sqrt{}", "\\sqrt{}", 1),
        MathTemplate("\\sum_{}^{}", "\\sum_{}^{}", 4),
        MathTemplate("\\int_{}^{}", "\\int_{}^{}", 4),
        MathTemplate("\\lim_{}", "\\lim_{}", 1),
        MathTemplate("\\left( \\right)", "\\left( \\right)", 8),
        MathTemplate("\\pi", "\\pi", 0),
        MathTemplate("\\theta", "\\theta", 0),
        MathTemplate("\\alpha", "\\alpha", 0),
        MathTemplate("\\beta", "\\beta", 0),
        MathTemplate("\\infty", "\\infty", 0),
        MathTemplate("\\le", "\\le", 0),
        MathTemplate("\\ge", "\\ge", 0),
        MathTemplate("\\ne", "\\ne", 0),
        MathTemplate("\\pm", "\\pm", 0),
        MathTemplate("\\times", "\\times", 0),
        MathTemplate("\\cdot", "\\cdot", 0),
        MathTemplate("\\to", "\\to", 0),
        MathTemplate("\\Rightarrow", "\\Rightarrow", 0),
        MathTemplate("\\partial", "\\partial", 0),
        MathTemplate("\\Delta", "\\Delta", 0)
    )

    /** Inserts [template] at [caret] within [text] and returns the new text and the new caret offset. */
    fun insert(text: String, caret: Int, template: MathTemplate): Pair<String, Int> {
        val clamped = caret.coerceIn(0, text.length)
        val newText = text.replaceRange(clamped, clamped, template.insertText)
        val newCaret = (clamped + template.insertText.length - template.cursorBack)
            .coerceIn(0, clamped + template.insertText.length)
        return newText to newCaret
    }
}
