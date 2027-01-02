package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Selection
import android.util.AttributeSet
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText

/**
 * The tiny text-input holder for edit sessions: a 1x1 px, alpha-0 [EditText]
 * that is VISIBLE (not GONE — it must stay focusable for the IME) and never
 * drawn ([onDraw] is a no-op). It only holds the [android.text.Editable];
 * the real text is drawn by the page canvas path as a draft item.
 *
 * Input config: `text | multiline` with autocorrect/suggestions disabled so
 * the IME does not interfere with LaTeX source or plain text entry. IME
 * options `NO_EXTRACT_UI | NO_FULLSCREEN`. Placed under the toolbar in the
 * PageView so it can never steal a touch from a button.
 *
 * A [InputFilter.LengthFilter] caps the text at [MAX_TEXT_CHARS] characters:
 * worst case 4 UTF-8 bytes per char stays under the on-disk
 * [PageFile.MAX_TEXT_BYTES] limit (see [MAX_TEXT_CHARS] in Page.kt).
 *
 * Delete handling: [onCreateInputConnection] wraps the returned
 * [InputConnection] so every delete/compose/commit call is logged
 * (tag `NoatInput`, behind [DEBUG_INPUT]) and a hardware/IME Delete key
 * (KEYCODE_DEL) is handled directly on the [Editable] when the IME's
 * deleteSurroundingText would otherwise miss a stale text view. In MATH
   sessions, [onStructuralBackspace] can delete an empty "{}" slot in one step.
 */
class TextInputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : EditText(context, attrs, defStyleAttr) {

    /** When true, every input connection call is logged with tag "NoatInput". */
    private val DEBUG_INPUT = true

    private val TAG = "NoatInput"

    /** The active length cap ([MAX_TEXT_CHARS] for text, [MAX_MATH_CHARS] for math). */
    private var maxChars = MAX_TEXT_CHARS

    init {
        layoutParams = ViewGroup.LayoutParams(1, 1)
        alpha = 0f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        isFocusable = true
        isFocusableInTouchMode = true
        filters = arrayOf(InputFilter.LengthFilter(MAX_TEXT_CHARS))
    }

    /** Replaces the length cap: [MAX_TEXT_CHARS] for text, [MAX_MATH_CHARS] for math. */
    fun setMaxChars(maxChars: Int) {
        this.maxChars = maxChars
        filters = arrayOf(InputFilter.LengthFilter(maxChars))
    }

    /**
     * Hardware-keyboard shortcuts: Ctrl+A/C/X/V select all / copy / cut / paste
     * the draft, matching the action row ([TextEditActionRow]). The paste keeps
     * the [maxChars] cap. Returns true when a shortcut was consumed.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed) {
            val editable = text
            when (keyCode) {
                KeyEvent.KEYCODE_A -> {
                    editable?.let { Selection.setSelection(it, 0, it.length) }
                    return true
                }
                KeyEvent.KEYCODE_C -> return TextClipboard.copySelection(context, editable ?: return false)
                KeyEvent.KEYCODE_X -> return TextClipboard.cutSelection(context, editable ?: return false)
                KeyEvent.KEYCODE_V -> return TextClipboard.paste(context, editable ?: return false, maxChars)
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDraw(canvas: Canvas) {
        // Never drawn: the real text is drawn by the page canvas path.
    }

    /**
     * Optional structural backspace handler: (text, caret) -> (newText, newCaret)
     * or null. Set by [TextEditController] only for MATH sessions so an empty
     * "{}" slot is deleted in one backspace.
     */
    var onStructuralBackspace: ((text: String, caret: Int) -> Pair<String, Int>?)? = null

    /** Notified when the selection moves without a text change; set by the edit controller. */
    var onSelectionChangedListener: (() -> Unit)? = null

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        onSelectionChangedListener?.invoke()
    }

    override fun onCreateInputConnection(editorInfo: EditorInfo): InputConnection {
        val ic = super.onCreateInputConnection(editorInfo)
        return object : InputConnectionWrapper(ic, false) {
            private fun log(tagMsg: String) {
                if (DEBUG_INPUT) Log.d(TAG, tagMsg)
            }

            private fun clampBeforeAfter(before: Int, after: Int): IntArray {
                val text = this@TextInputView.text
                val len = text?.length ?: 0
                val start = Selection.getSelectionStart(text)
                val end = Selection.getSelectionEnd(text)
                val s = start.coerceIn(0, len)
                val e = end.coerceIn(0, len)
                val actualBefore = minOf(before, s)
                val actualAfter = minOf(after, len - e)
                return intArrayOf(actualBefore, actualAfter, s, e)
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val ca = clampBeforeAfter(beforeLength, afterLength)
                val b = ca[0]; val a = ca[1]; val s = ca[2]; val e = ca[3]
                log("deleteSurroundingText before=$beforeLength after=$afterLength -> clamped before=$b after=$a len=${this@TextInputView.text?.length ?: 0} sel=$s-$e")
                return super.deleteSurroundingText(b, a)
            }

            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                val ca = clampBeforeAfter(beforeLength, afterLength)
                val b = ca[0]; val a = ca[1]
                log("deleteSurroundingTextInCodePoints before=$beforeLength after=$afterLength -> clamped before=$b after=$a")
                return super.deleteSurroundingTextInCodePoints(b, a)
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DEL) {
                    val editable = this@TextInputView.text
                    if (editable != null && editable.length > 0) {
                        // Structural backspace for empty "{}" slots in math sessions.
                        val structural = onStructuralBackspace?.invoke(editable.toString(), selectionEnd)
                        if (structural != null) {
                            this@TextInputView.setText(structural.first)
                            this@TextInputView.setSelection(structural.second)
                            log("structuralBackspace caret=${structural.second}")
                            return true
                        }
                        val start = selectionStart
                        val end = selectionEnd
                        if (start != end) {
                            // Delete the selection.
                            val s = minOf(start, end)
                            val e = maxOf(start, end)
                            editable.delete(s, e)
                            log("deleteKey selection $s-$e")
                            return true
                        } else if (start > 0) {
                            // Delete the character before the caret, surrogate-pair safe.
                            val deleteStart = if (start > 1 &&
                                Character.isLowSurrogate(editable[start - 1]) &&
                                Character.isHighSurrogate(editable[start - 2])) {
                                start - 2
                            } else {
                                start - 1
                            }
                            editable.delete(deleteStart, start)
                            log("deleteKey char-before-caret at $deleteStart")
                            return true
                        }
                    }
                }
                return super.sendKeyEvent(event)
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                log("setComposingText text='$text' pos=$newCursorPosition")
                return super.setComposingText(text, newCursorPosition)
            }

            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                log("commitText text='$text' pos=$newCursorPosition")
                return super.commitText(text, newCursorPosition)
            }
        }
    }
}
