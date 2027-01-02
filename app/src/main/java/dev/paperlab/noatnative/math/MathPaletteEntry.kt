package dev.paperlab.noatnative.math

/**
 * One palette button: what is drawn ([previewLatex]), what is inserted
 * ([insertText]), where the caret lands ([cursorBack]), and the accessibility
 * label. Pure: no Android types, unit-testable on a plain JVM.
 *
 * [previewLatex] is typeset through [MathEngine.draw] on the button canvas as
 * standard printed notation (a drawn fraction, root, integral, matrix — never
 * raw commands such as "\frac"). [insertText] is the LaTeX pasted at the caret
 * of the math input; [cursorBack] moves the caret back from the end of the
 * inserted text, typically inside the first braces of a structural template.
 */
data class MathPaletteEntry(
    val category: MathPaletteCategory,
    /** LaTeX drawn on the button as standard printed notation. */
    val previewLatex: String,
    /** LaTeX inserted at the caret when the button is tapped. */
    val insertText: String,
    /**
     * Characters to move the caret back from the end of [insertText] (>= 0,
     * <= insertText.length). For `X{}` templates this is 1 (inside the braces);
     * for `\frac{}{}` it is 3 (inside the numerator).
     */
    val cursorBack: Int,
    /** Accessibility label for the button (TalkBack). */
    val accessibilityLabel: String
)

/** Palette categories, each shown under its own chip. */
enum class MathPaletteCategory(
    val displayName: String,
    /** Chip order within the category strip. */
    val order: Int
) {
    NUMBERS("Numbers (K-2)", 1),
    ARITHMETIC("Arithmetic (3-5)", 2),
    FRACTIONS("Fractions and ratio (6-8)", 3),
    GEOMETRY("Geometry", 4),
    ALGEBRA("Algebra", 5),
    FUNCTIONS("Functions", 6),
    CALCULUS("Calculus", 7),
    SETS_LOGIC("Sets and logic", 8),
    GREEK("Greek", 9),
    ARROWS("Arrows", 10),
    ACCENTS("Accents", 11),
    DELIMITERS("Delimiters", 12),
    BRACES("Braces", 13),
    OVERSUNDER("Over/Under", 14),
    MATRICES("Matrices", 15),
    PROBABILITY("Probability", 16);

    companion object {
        /** All categories in chip order. */
        val ordered: List<MathPaletteCategory> = values().sortedBy { it.order }
    }
}

/**
 * Pure: inserts [insertText] at [caret] in [text]. With a selection
 * ([selectionStart] != [selectionEnd]), the selection is wrapped into the
 * first `{}` slot of [insertText] if one exists. Returns the new text and
 * the new caret offset (moved [cursorBack] characters back from the end of
 * the inserted text).
 */
fun insertSnippetPure(
    text: String,
    caret: Int,
    selectionStart: Int,
    selectionEnd: Int,
    insertText: String,
    cursorBack: Int
): Pair<String, Int> {
    val clampedCaret = caret.coerceIn(0, text.length)
    val clampedStart = selectionStart.coerceIn(0, text.length)
    val clampedEnd = selectionEnd.coerceIn(0, text.length)

    if (clampedStart != clampedEnd) {
        // Wrap the selection into the first {} slot if one exists.
        val selected = text.subSequence(clampedStart, clampedEnd).toString()
        val firstBrace = insertText.indexOf("{}")
        val wrapped = if (firstBrace >= 0) {
            insertText.replaceRange(firstBrace, firstBrace + 2, "{$selected}")
        } else {
            insertText
        }
        val newText = text.replaceRange(clampedStart, clampedEnd, wrapped)
        val newPos = (clampedStart + wrapped.length - cursorBack)
            .coerceIn(0, clampedStart + wrapped.length)
        return newText to newPos
    }

    val newText = text.replaceRange(clampedCaret, clampedCaret, insertText)
    val newPos = (clampedCaret + insertText.length - cursorBack)
        .coerceIn(0, clampedCaret + insertText.length)
    return newText to newPos
}

/**
 * Result of [insertSnippetPureWithRange]: the new text, the new caret offset,
 * the range of [text] that was replaced ([replaceStart]..[replaceEnd]), and
 * [insertedText] — the exact string to insert into that range (the
 * selection-wrapped template or the plain insertText). Callers must apply
 * `editable.replace(replaceStart, replaceEnd, insertedText)`, not `newText`,
 * because `newText` is the whole buffer and would duplicate existing text.
 */
data class SnippetResult(
    val newText: String,
    val newPos: Int,
    /** Start of the replaced range in the original text. */
    val replaceStart: Int,
    /** End (exclusive) of the replaced range in the original text. */
    val replaceEnd: Int,
    /** The exact string to insert into [replaceStart]..[replaceEnd]. */
    val insertedText: String
)

/**
 * Like [insertSnippetPure] but also returns the replaced range, so the caller
 * can apply the change to an [Editable] without replacing the whole buffer.
 */
fun insertSnippetPureWithRange(
    text: String,
    caret: Int,
    selectionStart: Int,
    selectionEnd: Int,
    insertText: String,
    cursorBack: Int
): SnippetResult {
    val clampedCaret = caret.coerceIn(0, text.length)
    val clampedStart = selectionStart.coerceIn(0, text.length)
    val clampedEnd = selectionEnd.coerceIn(0, text.length)

    if (clampedStart != clampedEnd) {
        val selected = text.subSequence(clampedStart, clampedEnd).toString()
        val firstBrace = insertText.indexOf("{}")
        val inserted = if (firstBrace >= 0) {
            insertText.replaceRange(firstBrace, firstBrace + 2, "{$selected}")
        } else {
            insertText
        }
        val newText = text.replaceRange(clampedStart, clampedEnd, inserted)
        val newPos = (clampedStart + inserted.length - cursorBack)
            .coerceIn(0, clampedStart + inserted.length)
        return SnippetResult(newText, newPos, clampedStart, clampedEnd, inserted)
    }

    val newText = text.replaceRange(clampedCaret, clampedCaret, insertText)
    val newPos = (clampedCaret + insertText.length - cursorBack)
        .coerceIn(0, clampedCaret + insertText.length)
    return SnippetResult(newText, newPos, clampedCaret, clampedCaret, insertText)
}
