package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.text.InputFilter
import android.text.InputType
import android.util.AttributeSet
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText

/**
 * The tiny text-input holder for edit sessions: a 1x1 px, alpha-0 [EditText]
 * that is VISIBLE (not GONE — it must stay focusable for the IME) and never
 * drawn ([onDraw] is a no-op). It only holds the [android.text.Editable];
 * the real text is drawn by the page canvas path as a draft item.
 *
 * Input config: `text | multiline`, IME options `NO_EXTRACT_UI |
 * NO_FULLSCREEN`. Placed under the toolbar in the PageView so it can never
 * steal a touch from a button.
 *
 * A [InputFilter.LengthFilter] caps the text at [MAX_TEXT_CHARS] characters:
 * worst case 4 UTF-8 bytes per char stays under the on-disk
 * [PageFile.MAX_TEXT_BYTES] limit (see [MAX_TEXT_CHARS] in Page.kt).
 */
class TextInputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : EditText(context, attrs, defStyleAttr) {

    init {
        layoutParams = ViewGroup.LayoutParams(1, 1)
        alpha = 0f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        isFocusable = true
        isFocusableInTouchMode = true
        filters = arrayOf(InputFilter.LengthFilter(MAX_TEXT_CHARS))
    }

    /** Replaces the length cap: [MAX_TEXT_CHARS] for text, [MAX_MATH_CHARS] for math. */
    fun setMaxChars(maxChars: Int) {
        filters = arrayOf(InputFilter.LengthFilter(maxChars))
    }

    override fun onDraw(canvas: Canvas) {
        // Never drawn: the real text is drawn by the page canvas path.
    }

    /** Notified when the selection moves without a text change; set by the edit controller. */
    var onSelectionChangedListener: (() -> Unit)? = null

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        onSelectionChangedListener?.invoke()
    }
}
