package dev.paperlab.noatnative

import android.content.Context

/**
 * Selection & clipboard API for the open TEXT/MATH draft: tap-to-place-caret,
 * drag-to-select, word select, select-all and plain-text cut/copy/paste.
 *
 * Lives apart from [TextEditController] to keep that file under the 400-line
 * cap; the extension receivers keep call sites unchanged (`edit.copySelection(...)`).
 * Selection moves are NOT muted here: every move goes through the normal
 * selection listener, which pushes a fresh draft (with the new selection) on
 * the canvas. Clipboard failures are swallowed by [TextClipboard] (it returns
 * Boolean, never throws). MATH sessions select the LaTeX source; the copied
 * text is the source itself.
 */

/** True while an edit session is open with a non-collapsed selection. */
val TextEditController.hasSelection: Boolean
    get() {
        val bounds = selectionBounds() ?: return false
        return bounds.second > bounds.first
    }

/** True while an edit session is open and its draft is non-empty. */
val TextEditController.hasDraftText: Boolean
    get() = !inputView.text.isNullOrEmpty()

/** The tappable bounds of the open draft (page units), or null when not editing / not layable. */
fun TextEditController.draftHitBounds(): TextBounds? {
    val session = editingSession ?: return null
    return draftHitBounds(session.draft, measure(session.draft.text))
}

/** The character offset of the open draft at the page-space point. */
fun TextEditController.draftOffsetAtPoint(pageX: Float, pageY: Float): Int {
    val session = editingSession ?: return 0
    return draftOffsetAtPoint(session.draft, measure(session.draft.text), pageX, pageY)
}

/** Collapses the selection at [offset] (tap behavior). No-op when not editing. */
fun TextEditController.collapseCaretAt(offset: Int) {
    if (editingSession == null) return
    val len = inputView.text?.length ?: return
    inputView.setSelection(offset.coerceIn(0, len))
}

/** Extends the selection from [anchor] to the offset at the point (drag-select). */
fun TextEditController.extendSelectionTo(pageX: Float, pageY: Float, anchor: Int) {
    if (editingSession == null) return
    val target = draftOffsetAtPoint(pageX, pageY)
    setSelectionRange(this, anchor, target)
}

/** Selects the word at the point (long-press); collapses to the offset on non-word chars. */
fun TextEditController.selectWordAt(pageX: Float, pageY: Float) {
    val session = editingSession ?: return
    val offset = draftOffsetAtPoint(pageX, pageY)
    val range = wordRangeAt(session.draft.text, offset)
    setSelectionRange(this, range.start, range.end)
}

/** Selects the whole draft. */
fun TextEditController.selectAllDraft() {
    if (editingSession == null) return
    inputView.text?.let { TextClipboard.selectAll(it) }
}

/** Copies the selected range to the clipboard; false when empty/unavailable. */
fun TextEditController.copySelection(context: Context): Boolean {
    if (editingSession == null) return false
    return inputView.text?.let { TextClipboard.copySelection(context, it) } ?: false
}

/** Cuts the selected range; false when empty/unavailable. */
fun TextEditController.cutSelection(context: Context): Boolean {
    if (editingSession == null) return false
    return inputView.text?.let { TextClipboard.cutSelection(context, it) } ?: false
}

/** Pastes the clipboard's plain text over the selection; false when unavailable/full. */
fun TextEditController.pasteSelection(context: Context): Boolean {
    val session = editingSession ?: return false
    val text = inputView.text ?: return false
    val maxChars = if (session.kind == ItemKind.MATH) MAX_MATH_CHARS else MAX_TEXT_CHARS
    return TextClipboard.paste(context, text, maxChars)
}

/** Page-unit widths over [text] backing the pure geometry helpers. */
private fun TextEditController.measure(text: String): (Int, Int) -> Float =
    { start, end -> typedPaint.measureText(text, start, end) }

/** Sets the selection to the normalized [a]..[b] range (the selection listener re-pushes the draft). */
private fun setSelectionRange(controller: TextEditController, a: Int, b: Int) {
    val len = controller.inputView.text?.length ?: return
    val start = minOf(a, b).coerceIn(0, len)
    val end = maxOf(a, b).coerceIn(0, len)
    controller.inputView.setSelection(start, end)
}
