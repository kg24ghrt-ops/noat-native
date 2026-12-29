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
 * The page toolbar: Undo, Redo, Pen/Eraser mode, Clear, Copy, Save to gallery.
 *
 * Built with one statement per line and no compressed formatting. The caller
 * ([PageView]) supplies the per-button callbacks and refreshes the enabled /
 * active state through [setCanUndo], [setCanRedo] and [setEraserMode].
 */
class PageToolbar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onUndo: () -> Unit = {},
    private val onRedo: () -> Unit = {},
    private val onModeToggle: (Button) -> Unit = {},
    private val onClear: () -> Unit = {},
    private val onCopy: () -> Unit = {},
    private val onSaveGallery: () -> Unit = {}
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    /** Undo button, exposed so [PageView.refreshToolbar] can toggle its enabled state. */
    val undoButton: Button

    /** Redo button, exposed so [PageView.refreshToolbar] can toggle its enabled state. */
    val redoButton: Button

    /** Pen / eraser mode button, exposed so [PageView.refreshToolbar] can toggle its background. */
    val modeButton: Button

    private val h: Int = context.resources.getDimension(R.dimen.toolbar_height).toInt()
    private val hp: Int = context.resources.getDimension(R.dimen.toolbar_button_padding_horizontal).toInt()
    private val mw: Int = context.resources.getDimension(R.dimen.toolbar_button_min_width).toInt()

    private val textDisabled: Int = ContextCompat.getColor(context, R.color.button_text_disabled)
    private val textEnabled: Int = ContextCompat.getColor(context, R.color.ink_dark)
    private val textColors = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_enabled)),
        intArrayOf(textDisabled, textEnabled)
    )

    init {
        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, h)
        setBackgroundResource(R.drawable.toolbar_background)
        isFillViewport = true

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, h
            )
        }

        undoButton = button(context.getString(R.string.toolbar_undo)) { onUndo() }
        redoButton = button(context.getString(R.string.toolbar_redo)) { onRedo() }
        modeButton = button(context.getString(R.string.toolbar_pen)) { bt -> onModeToggle(bt) }
        val clearButton = button(context.getString(R.string.toolbar_clear)) { onClear() }
        val copyButton = button(context.getString(R.string.toolbar_copy)) { onCopy() }
        copyButton.setOnLongClickListener { onCopyLongClick() }
        val saveButton = button(context.getString(R.string.toolbar_save_gallery)) { onSaveGallery() }

        row.addView(undoButton)
        row.addView(redoButton)
        row.addView(modeButton)
        row.addView(clearButton)
        row.addView(copyButton)
        row.addView(saveButton)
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
            setOnClickListener { onClick(this) }
        }
    }

    private fun onCopyLongClick(): Boolean {
        onCopy()
        return true
    }

    /** Enables/disables the Undo button. */
    fun setCanUndo(canUndo: Boolean) {
        undoButton.isEnabled = canUndo
    }

    /** Enables/disables the Redo button. */
    fun setCanRedo(canRedo: Boolean) {
        redoButton.isEnabled = canRedo
    }

    /** Sets the Pen/Eraser mode visual state. */
    fun setEraserMode(eraserMode: Boolean) {
        modeButton.setBackgroundResource(
            if (eraserMode) R.drawable.button_ripple_active else R.drawable.button_ripple
        )
        modeButton.text = context.getString(if (eraserMode) R.string.toolbar_eraser else R.string.toolbar_pen)
    }
}
