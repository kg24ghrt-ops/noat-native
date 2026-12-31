package dev.paperlab.noatnative

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout

/**
 * Owns the math palette and the TEXT Unicode row and their visibility:
 * - math palette: visible exactly while an edit session of kind MATH is open.
 * - Unicode row: visible exactly while an edit session of kind TEXT is open.
 * Both are hidden when no edit session is open.
 *
 * Remembers the last math category in memory only (lost when the activity is
 * recreated). Palette touches stay on the palette and never reach the page.
 */
class MathPaletteController @JvmOverloads constructor(
    context: Context,
    private val mathEngine: MathEngine,
    private val onEntryInsert: (MathPaletteEntry) -> Unit,
    private val onCharInsert: (String) -> Unit
) {
    /** The palette view (chips + button strip + grid toggle). */
    val palette: MathPaletteView =
        MathPaletteView(context, null, 0, mathEngine, onEntryInsert).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                this.gravity = Gravity.BOTTOM
            }
        }

    /** The TEXT Unicode row. */
    val unicodeRow: TextUnicodeRow =
        TextUnicodeRow(context, null, 0, onCharInsert).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                this.gravity = Gravity.BOTTOM
            }
        }

    /** Last selected math category, kept in memory only. */
    var lastCategory: MathPaletteCategory = MathPaletteCategory.NUMBERS

    /**
     * Shows/hides the palette or Unicode row based on the open edit session's
     * kind. Restores the last math category when showing the palette.
     */
    fun refresh(editingKind: ItemKind?) {
        when (editingKind) {
            ItemKind.MATH -> {
                palette.visibility = View.VISIBLE
                unicodeRow.visibility = View.GONE
                palette.showCategory(lastCategory)
            }
            ItemKind.TEXT -> {
                palette.visibility = View.GONE
                unicodeRow.visibility = View.VISIBLE
            }
            null -> {
                palette.visibility = View.GONE
                unicodeRow.visibility = View.GONE
            }
        }
    }

    /** True when (x, y) falls inside the palette or Unicode row bounds. */
    fun hits(x: Float, y: Float): Boolean =
        palette.hits(x, y) || unicodeRow.hits(x, y)
}

/** True when (x, y) falls inside [view]'s bounds. */
private fun View.hits(x: Float, y: Float): Boolean =
    x >= left && x <= right && y >= top && y <= bottom
