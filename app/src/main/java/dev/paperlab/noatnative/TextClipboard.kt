package dev.paperlab.noatnative

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Editable
import android.text.Selection

/**
 * Plain-text clipboard operations on the open edit session's [Editable].
 *
 * Replaces the selection on cut/paste (the caret collapses to the end of the
 * inserted text) and honours the per-kind character cap ([maxChars] — the
 * same caps [TextInputView] installs as an [android.text.InputFilter], which
 * direct [Editable.replace] bypasses). Every method is total: clipboard
 * access can throw on locked-down devices/OEMs, so all paths catch and
 * report Boolean success instead of throwing. Main thread only.
 */
object TextClipboard {

    /** True when the clipboard holds a coerced-to-text item. */
    fun canPaste(context: Context): Boolean = primaryPlainText(context) != null

    /** Copies the selected range to the clipboard; false when the selection is empty or the clipboard is unavailable. */
    fun copySelection(context: Context, editable: Editable): Boolean {
        val (start, end) = selection(editable) ?: return false
        if (start == end) return false
        return setClip(context, editable.subSequence(start, end).toString(), "noat-text")
    }

    /** Copies the selected range, then deletes it; false when the selection is empty or the clipboard is unavailable. */
    fun cutSelection(context: Context, editable: Editable): Boolean {
        val (start, end) = selection(editable) ?: return false
        if (start == end) return false
        if (!setClip(context, editable.subSequence(start, end).toString(), "noat-text")) return false
        editable.delete(start, end)
        return true
    }

    /**
     * Pastes the clipboard's plain text over the current selection, caret at
     * the end of the inserted text. The paste is truncated so the draft never
     * exceeds [maxChars] (worst case keeps the on-disk [PageFile.MAX_TEXT_BYTES]
     * contract). False when the clipboard is empty/unusable or nothing fits.
     */
    fun paste(context: Context, editable: Editable, maxChars: Int): Boolean {
        val pasted = primaryPlainText(context) ?: return false
        val (start, end) = selection(editable) ?: return false
        val room = maxChars - (editable.length - (end - start))
        if (room <= 0) return false
        val insert = if (pasted.length > room) pasted.substring(0, room) else pasted
        editable.replace(start, end, insert)
        Selection.setSelection(editable, start + insert.length)
        return true
    }

    /** Selects the whole draft. */
    fun selectAll(editable: Editable) {
        Selection.setSelection(editable, 0, editable.length)
    }

    /** The clipboard's primary item coerced to plain text (trimmed-down on huge content by the caller), or null. */
    private fun primaryPlainText(context: Context): String? = try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val item = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
        item.coerceToText(context)?.toString()?.takeIf { it.isNotEmpty() }
    } catch (ignored: Exception) {
        null
    }

    private fun setClip(context: Context, text: String, label: String): Boolean = try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (ignored: Exception) {
        false
    }

    /** Selection bounds, normalized; null when the Editable carries no Selection span. */
    private fun selection(editable: Editable): Pair<Int, Int>? {
        val a = Selection.getSelectionStart(editable)
        val b = Selection.getSelectionEnd(editable)
        if (a < 0 || b < 0) return null
        return minOf(a, b) to maxOf(a, b)
    }
}
