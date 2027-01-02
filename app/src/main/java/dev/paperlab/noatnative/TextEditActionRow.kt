package dev.paperlab.noatnative

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * The selection action row: a slim strip pinned directly below the top chrome
 * while a TEXT/MATH edit session is open, with four actions — Select all,
 * Cut, Copy, Paste (plain text, the open draft's own selection). Chips are
 * non-focusable so the hidden input keeps the keyboard; touches stay on the
 * row and never reach the page. [refreshState] reflects action availability:
 * Cut/Copy need a non-collapsed selection, Select all needs a non-empty
 * draft and Paste needs a non-empty text clipboard.
 */
class TextEditActionRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onAction: (EditAction) -> Unit
) : LinearLayout(context, attrs, defStyleAttr) {

    /** The actions the row exposes. */
    enum class EditAction { SELECT_ALL, CUT, COPY, PASTE }

    private val density: Float = context.resources.displayMetrics.density
    private val hp: Int = (8f * density + 0.5f).toInt()

    /** The chips in row order, kept to reflect enabled state. */
    private val chips = LinkedHashMap<EditAction, Chip>()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        isClickable = true
        // Surface-container strip behind the chips; the drawable resolves
        // ?attr/colorSurfaceContainer from the themed context.
        setBackgroundResource(R.drawable.chrome_surface_container)
        setPadding(hp, 0, hp, 0)

        chips[EditAction.SELECT_ALL] = actionChip(R.string.edit_action_select_all) { onAction(EditAction.SELECT_ALL) }
        chips[EditAction.CUT] = actionChip(R.string.edit_action_cut) { onAction(EditAction.CUT) }
        chips[EditAction.COPY] = actionChip(R.string.toolbar_copy) { onAction(EditAction.COPY) }
        chips[EditAction.PASTE] = actionChip(R.string.edit_action_paste) { onAction(EditAction.PASTE) }
        for (chip in chips.values) addView(chip)
    }

    /**
     * Reflects action availability. [canPaste] should come from the clipboard
     * (main thread; see [TextClipboard.canPaste]). Cut/Copy enable only with a
     * non-collapsed selection; Select all only with a non-empty draft.
     */
    fun refreshState(hasSelection: Boolean, hasDraftText: Boolean, canPaste: Boolean) {
        chips[EditAction.SELECT_ALL]?.isEnabled = hasDraftText
        chips[EditAction.CUT]?.isEnabled = hasSelection
        chips[EditAction.COPY]?.isEnabled = hasSelection
        chips[EditAction.PASTE]?.isEnabled = canPaste
    }

    /** True when (x, y) falls inside the row's own bounds; a GONE/INVISIBLE row never hits. */
    fun hits(x: Float, y: Float): Boolean =
        visibility == View.VISIBLE && bottom > top && right > left &&
            rectContains(x, y, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    /** A non-focusable action chip showing [labelRes]. */
    private fun actionChip(labelRes: Int, onClick: (Chip) -> Unit): Chip {
        // Theme attribute colorOnSurface, resolved from the themed context.
        val textColor = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurface
        )
        return Chip(context).apply {
            text = context.getString(labelRes)
            setOnClickListener { onClick(this) }
            isCheckable = false
            // Not focusable: the hidden input keeps focus and the keyboard stays up.
            isFocusable = false
            isFocusableInTouchMode = false
            setTextColor(textColor)
        }
    }
}
