package dev.paperlab.noatnative

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ToggleButton
import androidx.core.content.ContextCompat

/**
 * The math palette: a scrolling category chip row plus a scrolling button
 * strip for the chosen category, and one toggle for expanded grid mode.
 *
 * Layouts are created lazily the first time a category is shown (engine
 * ready, main thread). Each [MathPaletteButton] draws its preview through
 * [MathEngine.draw]; a failed preview falls back to a short plain label.
 * No bitmap caches anywhere.
 *
 * The expanded grid is capped at [GRID_MAX_HEIGHT_FRACTION] of the parent view's
 * height and scrolls internally. Button widths wrap content between
 * [MathPaletteButton.MIN_WIDTH_DP] and [MathPaletteButton.MAX_WIDTH_DP].
 */
class MathPaletteView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val mathEngine: MathEngine,
    private val onEntryInsert: (MathPaletteEntry) -> Unit
) : LinearLayout(context, attrs, defStyleAttr) {

    /** Fraction of the parent view height the expanded grid may occupy. */
    companion object {
        const val GRID_MAX_HEIGHT_FRACTION: Float = 0.40f
    }

    private val density: Float = context.resources.getDisplayMetrics().density
    private val buttonHeightPx: Int = (50f * density + 0.5f).toInt()
    private val chipHeightPx: Int = (32f * density + 0.5f).toInt()

    /** The currently selected category. */
    var currentCategory: MathPaletteCategory = MathPaletteCategory.NUMBERS
        private set

    /** Whether expanded grid mode is active. */
    var gridMode: Boolean = false
        private set

    /** Invoked when the palette's own measured height changes. */
    var onHeightChanged: (() -> Unit)? = null

    private val chipRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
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
    }
    private val gridToggle = ToggleButton(context).apply {
        textOn = "Grid"
        textOff = "List"
        isChecked = false
    }

    /** Built once per category, lazily on first show. */
    private val buttonsByEntry = mutableMapOf<MathPaletteEntry, MathPaletteButton>()

    /** Current cap (px) for the expanded grid height = 40% of parent height. */
    private var maxGridHeightPx = Int.MAX_VALUE
    private var lastPaletteHeight = -1

    init {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)

        // Category chip row.
        val chipScroll = HorizontalScrollView(context).apply {
            setHorizontalScrollBarEnabled(false)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, chipHeightPx)
        }
        for (cat in MathPaletteCategory.ordered) {
            val chip = ButtonFactory.categoryChip(context, cat.displayName) {
                showCategory(cat)
            }
            chipRow.addView(chip)
        }
        chipScroll.addView(chipRow)
        addView(chipScroll)

        // Button area: strip and grid, only one visible at a time.
        stripScroll.addView(stripContainer)
        gridScroll.addView(gridContainer)
        addView(stripScroll)
        addView(gridScroll)

        // Grid toggle.
        gridToggle.setOnCheckedChangeListener { _, isChecked ->
            gridMode = isChecked
            stripScroll.visibility = if (isChecked) View.GONE else View.VISIBLE
            gridScroll.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyGridHeightCap()
            if (isChecked) buildGrid() else buildStrip()
        }
        addView(gridToggle)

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
        refreshChips()
        applyGridHeightCap()
        if (gridMode) buildGrid() else buildStrip()
    }

    private fun refreshChips() {
        for (i in 0 until chipRow.childCount) {
            val child = chipRow.getChildAt(i)
            val cat = MathPaletteCategory.ordered[i]
            child.isEnabled = cat != currentCategory
        }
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
}

/** Simple factory for category chips (keeps this file focused on layout). */
object ButtonFactory {
    fun categoryChip(context: Context, label: String, onClick: () -> Unit): android.widget.Button {
        return android.widget.Button(context).apply {
            this.text = label
            setAllCaps(false)
            setBackgroundResource(R.drawable.button_ripple)
            setTextColor(
                ContextCompat.getColor(context, R.color.ink_dark)
            )
            setOnClickListener { onClick() }
        }
    }
}
