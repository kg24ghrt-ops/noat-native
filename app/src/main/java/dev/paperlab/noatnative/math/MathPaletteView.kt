package dev.paperlab.noatnative.math

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import dev.paperlab.noatnative.R
import dev.paperlab.noatnative.rectContains

/**
 * The math palette: a Material 3 surface panel with rounded top corners.
 *
 * Row 1: a horizontally scrolling [ChipGroup] of single-selection category
 * chips, with a grid/list toggle icon button at the right end of the same
 * row. Row 2: the button strip (list mode) or the capped grid (grid mode).
 * The palette has two rows, not three.
 *
 * Layouts are created lazily the first time a category is shown (engine
 * ready, main thread). Each [MathPaletteButton] draws its preview through
 * [MathEngine.draw]; a failed preview falls back to a short plain label.
 * Buttons keep a rounded tonal background (colorSurfaceContainerHighest,
 * 12dp radius) and a ripple foreground. No bitmap caches anywhere.
 *
 * The expanded grid is capped at [GRID_MAX_HEIGHT_FRACTION] of the parent view's
 * height and scrolls internally.
 */
class MathPaletteView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val mathEngine: MathEngine,
    private val onEntryInsert: (MathPaletteEntry) -> Unit,
    private val onStepsRequested: () -> Unit = {}
) : LinearLayout(context, attrs, defStyleAttr) {

    /** Fraction of the parent view height the expanded grid may occupy. */
    companion object {
        const val GRID_MAX_HEIGHT_FRACTION: Float = 0.40f
    }

    private val density: Float = context.resources.getDisplayMetrics().density
    private val buttonHeightPx: Int = (50f * density + 0.5f).toInt()
    private val rowHeightPx: Int = (56f * density + 0.5f).toInt()

    init {
        // Consume touches anywhere on the palette (including the panel
        // background between buttons) so they never fall through to the page.
        isClickable = true
    }

    /** The currently selected category. */
    var currentCategory: MathPaletteCategory = MathPaletteCategory.NUMBERS
        private set

    /** Whether expanded grid mode is active. */
    var gridMode: Boolean = false
        private set

    /** Invoked when the palette's own measured height changes. */
    var onHeightChanged: (() -> Unit)? = null

    private val chipGroup = ChipGroup(context).apply {
        setSingleSelection(true)
        setSelectionRequired(true)
    }
    private val row1 = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val row1Scroll = HorizontalScrollView(context).apply {
        setHorizontalScrollBarEnabled(false)
    }
    private val stripScroll = HorizontalScrollView(context).apply {
        setHorizontalScrollBarEnabled(false)
    }
    private val stripContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    private val gridScroll = ScrollView(context).apply {
        setVerticalScrollBarEnabled(false)
    }
    private val gridContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
    }

    /** Built once per category, lazily on first show. */
    private val buttonsByEntry = mutableMapOf<MathPaletteEntry, MathPaletteButton>()

    /** Current cap (px) for the expanded grid height = 40% of parent height. */
    private var maxGridHeightPx = Int.MAX_VALUE
    private var lastPaletteHeight = -1

    private lateinit var gridToggle: MaterialButton
    private lateinit var stepsButton: MaterialButton

    init {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        // Surface-container panel with rounded top corners (theme-resolved).
        setBackgroundResource(R.drawable.palette_panel_bg)

        // Row 1: category chips + grid/list toggle.
        for (cat in MathPaletteCategory.ordered) {
            val chip = Chip(context).apply {
                text = cat.displayName
                isCheckable = true
                setOnClickListener { showCategory(cat) }
            }
            chipGroup.addView(chip)
        }
        row1.addView(chipGroup)

        stepsButton = MaterialButton(context).apply {
            contentDescription = context.getString(R.string.content_desc_steps)
            setIconResource(R.drawable.ic_function)
            iconGravity = Gravity.END
            setAllCaps(false)
            setPadding(12, 0, 12, 0)
            minWidth = (40f * density).toInt()
            minHeight = rowHeightPx
            setOnClickListener { onStepsRequested() }
        }
        row1.addView(stepsButton)

        gridToggle = MaterialButton(context).apply {
            contentDescription = context.getString(R.string.content_desc_grid_toggle)
            setIconResource(R.drawable.ic_grid_view)
            iconGravity = Gravity.END
            setAllCaps(false)
            setPadding(12, 0, 12, 0)
            minWidth = (40f * density).toInt()
            minHeight = rowHeightPx
            setOnClickListener {
                gridMode = !gridMode
                updateToggleIcon()
                stripScroll.visibility = if (gridMode) View.GONE else View.VISIBLE
                gridScroll.visibility = if (gridMode) View.VISIBLE else View.GONE
                applyGridHeightCap()
                if (gridMode) buildGrid() else buildStrip()
            }
        }
        row1.addView(gridToggle)

        row1Scroll.addView(row1)
        addView(row1Scroll)

        // Row 2: strip and grid, only one visible at a time.
        stripScroll.addView(stripContainer)
        gridScroll.addView(gridContainer)
        addView(stripScroll)
        addView(gridScroll)

        // Re-apply the grid cap and notify height changes whenever the palette
        // is laid out (parent resize, category switch, grid toggle).
        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val parentView = parent as? View
            if (parentView != null) {
                val cap = (parentView.height * GRID_MAX_HEIGHT_FRACTION).toInt().coerceAtLeast(1)
                if (cap != maxGridHeightPx) {
                    maxGridHeightPx = cap
                    applyGridHeightCap()
                }
            }
            val h = bottom - top
            if (h != lastPaletteHeight) {
                lastPaletteHeight = h
                onHeightChanged?.invoke()
            }
        }

        showCategory(MathPaletteCategory.NUMBERS)
    }

    /** Switches to [category], building its buttons lazily on first show. */
    fun showCategory(category: MathPaletteCategory) {
        currentCategory = category
        // Refresh the chip states.
        for (i in 0 until chipGroup.childCount) {
            val child = chipGroup.getChildAt(i)
            if (child is Chip) {
                child.isChecked = MathPaletteCategory.ordered[i] == category
            }
        }
        applyGridHeightCap()
        if (gridMode) buildGrid() else buildStrip()
    }

    private fun updateToggleIcon() {
        gridToggle.setIconResource(if (gridMode) R.drawable.ic_view_agenda else R.drawable.ic_grid_view)
        gridToggle.contentDescription = context.getString(
            if (gridMode) R.string.content_desc_list_view else R.string.content_desc_grid_view
        )
    }

    /** Caps the expanded grid scroll view at 40% of the parent height. */
    private fun applyGridHeightCap() {
        if (gridMode && gridScroll.parent == this) {
            val cap = maxGridHeightPx.coerceAtLeast(1)
            gridScroll.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, cap)
        } else if (!gridMode) {
            gridScroll.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
    }

    /** Builds the horizontal strip of buttons for the current category. */
    private fun buildStrip() {
        stripContainer.removeAllViews()
        val entries = MathPalette.entriesFor(currentCategory)
        for (entry in entries) {
            val button = getOrCreateButton(entry)
            stripContainer.addView(button)
            button.tryLayout()
        }
    }

    /** Builds the grid of buttons for the current category (4 columns). */
    private fun buildGrid() {
        gridContainer.removeAllViews()
        val entries = MathPalette.entriesFor(currentCategory)
        var row: LinearLayout? = null
        for (i in entries.indices) {
            if (i % 4 == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                gridContainer.addView(row)
            }
            val button = getOrCreateButton(entries[i])
            row!!.addView(button)
            button.tryLayout()
        }
        applyGridHeightCap()
    }

    private fun getOrCreateButton(entry: MathPaletteEntry): MathPaletteButton {
        return buttonsByEntry.getOrPut(entry) {
            MathPaletteButton(context, null, 0, entry, mathEngine).apply {
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, buttonHeightPx)
                setOnClickListener { onEntryInsert(entry) }
            }
        }
    }

    /** Asks every built button to (re)attempt its layout and invalidate. */
    fun retryAllLayouts() {
        for (button in buttonsByEntry.values) {
            button.retryLayout()
        }
    }

    /** True when (x, y) falls inside the palette's own bounds; a GONE/INVISIBLE palette never hits. */
    fun hits(x: Float, y: Float): Boolean =
        visibility == View.VISIBLE && bottom > top && right > left &&
            rectContains(x, y, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
}
