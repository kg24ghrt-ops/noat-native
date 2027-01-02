package dev.paperlab.noatnative

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * A row of assist-style chips shown while a TEXT (not MATH) edit session is
 * open. Each chip inserts its Unicode character at the caret of the hidden
 * input. Chips sit on a surface-container strip and are non-focusable so the
 * keyboard stays up.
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
    private val hp: Int = (8f * density + 0.5f).toInt()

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
        // Consume touches anywhere on the row (including the panel background
        // between chips) so they never fall through to the page.
        isClickable = true
        isFocusableInTouchMode = false
        // Surface-container strip behind the chips; the drawable resolves
        // ?attr/colorSurfaceContainer from the themed context.
        setBackgroundResource(R.drawable.chrome_surface_container)

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT)
            setPadding(hp, 0, hp, 0)
        }

        for ((char, label) in UNICODE_CHARS) {
            row.addView(unicodeChip(char, label) { onCharInsert(char) })
        }

        addView(row)
    }

    /** True when (x, y) falls inside the row's own bounds; a GONE/INVISIBLE row never hits. */
    fun hits(x: Float, y: Float): Boolean =
        visibility == View.VISIBLE && bottom > top && right > left &&
            rectContains(x, y, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    private fun unicodeChip(char: String, label: String, onClick: (Chip) -> Unit): Chip {
        // Theme attribute colorOnSurface, resolved from the themed context.
        val textColor = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurface
        )
        return Chip(context).apply {
            this.text = label
            setOnClickListener { onClick(this) }
            isCheckable = false
            // Not focusable: the hidden input keeps focus and the keyboard stays up.
            isFocusable = false
            isFocusableInTouchMode = false
            setTextColor(textColor)
        }
    }
}
