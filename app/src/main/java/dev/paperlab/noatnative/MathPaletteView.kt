package dev.paperlab.noatnative

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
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
 */
class MathPaletteView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val mathEngine: MathEngine,
    private val onEntryInsert: (MathPaletteEntry) -> Unit
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density: Float = context.resources.getDisplayMetrics().density
    private val buttonWidthPx: Int = (60f * density + 0.5f).toInt()
    private val buttonHeightPx: Int = (50f * density + 0.5f).toInt()
    private val chipHeightPx: Int = (32f * density + 0.5f).toInt()

    /** The currently selected category. */
    var currentCategory: MathPaletteCategory = MathPaletteCategory.NUMBERS
        private set

    /** Whether expanded grid mode is active. */
    var gridMode: Boolean = false
        private set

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
            if (isChecked) buildGrid() else buildStrip()
        }
        addView(gridToggle)

        showCategory(MathPaletteCategory.NUMBERS)
    }

    /** Switches to [category], building its buttons lazily on first show. */
    fun showCategory(category: MathPaletteCategory) {
        currentCategory = category
        refreshChips()
        if (gridMode) buildGrid() else buildStrip()
    }

    private fun refreshChips() {
        for (i in 0 until chipRow.childCount) {
            val child = chipRow.getChildAt(i)
            val cat = MathPaletteCategory.ordered[i]
            child.isEnabled = cat != currentCategory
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
    }

    private fun getOrCreateButton(entry: MathPaletteEntry): MathPaletteButton {
        return buttonsByEntry.getOrPut(entry) {
            MathPaletteButton(context, null, 0, entry, mathEngine).apply {
                layoutParams = LinearLayout.LayoutParams(buttonWidthPx, buttonHeightPx)
                setOnClickListener { onEntryInsert(entry) }
            }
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
