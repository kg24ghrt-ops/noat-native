package dev.paperlab.noatnative

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

/**
 * A row of Unicode buttons shown while a TEXT (not MATH) edit session is
 * open. Each button inserts its Unicode character at the caret of the hidden
 * input. Buttons are non-focusable so the keyboard stays up.
 *
 * Characters: multiplication sign, division sign, minus, plus-minus,
 * not-equal, less-or-equal, greater-or-equal, approx, one half, one quarter,
 * three quarters, degree, percent, square root, pi.
 */
class TextUnicodeRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onCharInsert: (String) -> Unit
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    private val density: Float = context.resources.getDisplayMetrics().density
    private val h: Int = (40f * density + 0.5f).toInt()
    private val hp: Int = (6f * density + 0.5f).toInt()
    private val mw: Int = (34f * density + 0.5f).toInt()

    private val textDisabled: Int = ContextCompat.getColor(context, R.color.button_text_disabled)
    private val textEnabled: Int = ContextCompat.getColor(context, R.color.ink_dark)

    /** (Unicode character, display label). */
    private val UNICODE_CHARS = listOf(
        "\u00D7" to "×",      // multiplication sign
        "\u00F7" to "÷",      // division sign
        "\u2212" to "−",      // minus
        "\u00B1" to "±",      // plus-minus
        "\u2260" to "≠",      // not-equal
        "\u2264" to "≤",      // less-or-equal
        "\u2265" to "≥",      // greater-or-equal
        "\u2248" to "≈",      // approx
        "\u00BD" to "½",      // one half
        "\u00BC" to "¼",      // one quarter
        "\u00BE" to "¾",      // three quarters
        "\u00B0" to "°",      // degree
        "\u0025" to "%",      // percent
        "\u221A" to "√",      // square root
        "\u03C0" to "π"       // pi
    )

    init {
        setHorizontalScrollBarEnabled(false)
        isFocusableInTouchMode = false

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, h)
        }

        for ((char, label) in UNICODE_CHARS) {
            row.addView(unicodeButton(char, label) { onCharInsert(char) })
        }

        addView(row)
    }

    private fun unicodeButton(char: String, label: String, onClick: (Button) -> Unit): Button {
        return Button(context).apply {
            this.text = label
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, h).apply {
                gravity = Gravity.TOP
            }
            minHeight = h
            this.minWidth = mw
            setSingleLine(true)
            setAllCaps(false)
            setPadding(hp, 0, hp, 0)
            setBackgroundResource(R.drawable.button_ripple)
            setTextColor(textEnabled)
            // Not focusable: the hidden input keeps focus and the keyboard stays up.
            isFocusable = false
            isFocusableInTouchMode = false
            setOnClickListener { onClick(this) }
        }
    }
}
