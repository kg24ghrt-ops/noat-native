package dev.paperlab.noatnative

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

/**
 * The math helper row: a horizontally scrolling row of small template buttons
 * shown just above the bottom padding (i.e. just above the keyboard when it is
 * open) while a MATH edit session is open. It lives in [PageView], separate
 * from the toolbar, and is hidden when no MATH session is open.
 *
 * Each button inserts its [MathTemplate] at the caret of the hidden input
 * proxy ([TextEditController.insertTemplate]) and leaves the caret inside the
 * first braces. Buttons are not focusable, so they never take focus from or
 * dismiss the keyboard. The host decides on ACTION_DOWN whether a gesture
 * started on the row's bounds, and those gestures never reach the page.
 */
class MathHelperRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onTemplateInsert: (MathTemplate) -> Unit
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    private val h: Int = context.resources.getDimension(R.dimen.math_helper_row_height).toInt()
    private val hp: Int = context.resources.getDimension(R.dimen.math_helper_button_padding_horizontal).toInt()
    private val mw: Int = context.resources.getDimension(R.dimen.math_helper_button_min_width).toInt()

    private val textColors = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_enabled)),
        intArrayOf(
            ContextCompat.getColor(context, R.color.button_text_disabled),
            ContextCompat.getColor(context, R.color.ink_dark)
        )
    )

    init {
        setHorizontalScrollBarEnabled(false)
        isFocusableInTouchMode = false

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, h
            )
        }

        for (template in MathTemplates.all) {
            row.addView(button(template.label) { onTemplateInsert(template) })
        }

        addView(row)
    }

    private fun button(text: String, onClick: (Button) -> Unit): Button {
        return Button(context).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, h).apply {
                gravity = Gravity.TOP
            }
            minHeight = h
            this.minWidth = mw
            setSingleLine(true)
            setEllipsize(android.text.TextUtils.TruncateAt.END)
            setAllCaps(false)
            setPadding(hp, 0, hp, 0)
            setBackgroundResource(R.drawable.button_ripple)
            setTextColor(textColors)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, context.resources.getDimension(R.dimen.math_helper_text_size) / context.resources.displayMetrics.density)
            // Not focusable: the hidden input keeps focus and the keyboard stays up.
            isFocusable = false
            isFocusableInTouchMode = false
            setOnClickListener { onClick(this) }
        }
    }
}
