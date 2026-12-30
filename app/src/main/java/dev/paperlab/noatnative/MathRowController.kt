package dev.paperlab.noatnative

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout

/**
 * Owns the math helper row and its visibility: visible exactly while an edit
 * session of kind MATH is open (not merely while the active tool is MATH).
 * The row view itself is added to the page by [PageView]; this controller
 * exposes it plus [refresh] and a hit test for the toolbar/row gesture rule.
 */
class MathRowController @JvmOverloads constructor(
    context: Context,
    private val onTemplateInsert: (MathTemplate) -> Unit
) {
    val row: MathHelperRow = MathHelperRow(context) { onTemplateInsert(it) }.apply {
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM
        }
    }

    /** Shows the row exactly while an edit session of kind MATH is open. */
    fun refresh(isMathSessionOpen: Boolean) {
        row.visibility = if (isMathSessionOpen) View.VISIBLE else View.GONE
    }

    fun hits(x: Float, y: Float): Boolean =
        x >= row.left && x <= row.right && y >= row.top && y <= row.bottom
}
