package dev.paperlab.noatnative

/**
 * What a finished text edit does to the page store. Pure decision function
 * ([textCommitAction]) so the commit rules are unit-testable; applying the
 * decision happens in the view layer.
 */
enum class TextCommitAction {
    /** Nothing to do: the page must NOT be marked dirty. */
    NONE,

    /** A new item with text: append it to the store. */
    ADD,

    /** An existing item whose text changed: replace old item -> new item. */
    REPLACE,

    /** An existing item edited down to blank: erase the whole item. */
    ERASE
}

/** True when [text] is blank (empty or whitespace only). */
private fun isBlank(text: String): Boolean = text.isBlank()

/**
 * The commit decision for one finished text edit. Pure.
 *
 * Rules (applied in this order):
 * - new + blank -> [TextCommitAction.NONE] (nothing was typed).
 * - new + text -> [TextCommitAction.ADD].
 * - edit + unchanged -> [TextCommitAction.NONE] (the page is not dirty).
 * - edit + changed -> [TextCommitAction.REPLACE].
 * - edit + changed + blank -> [TextCommitAction.ERASE].
 *
 * [originalText] is null for a new item and the previous text for an edit.
 */
fun textCommitAction(isNew: Boolean, originalText: String?, newText: String): TextCommitAction {
    if (isNew) {
        return if (isBlank(newText)) TextCommitAction.NONE else TextCommitAction.ADD
    }
    val original = originalText ?: ""
    if (newText == original) return TextCommitAction.NONE
    if (isBlank(newText)) return TextCommitAction.ERASE
    return TextCommitAction.REPLACE
}