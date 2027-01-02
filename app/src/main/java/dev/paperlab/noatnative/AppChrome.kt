package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The app chrome: a Material 3 top bar plus a tool-selector capsule.
 *
 * Layout (vertical):
 *   [top bar]  colorSurface background (light and dark via the theme), no shadow —
 *              compact M3 icon buttons (48dp touch target, 24dp icon) for
 *              Undo/Redo on the left, an overflow icon button ("Save to gallery",
 *              "Copy results", "Clear page") on the right. Disabled Undo/Redo
 *              are visibly disabled via the M3 icon-button disabled tint.
 *   [tool row] floating capsule (surfaceContainerHighest, full-round corners)
 *              holding a MaterialButtonToggleGroup of four segmented icon+label
 *              buttons: Pen, Eraser, Text, Math. Single selection, selection
 *              required. Segmented-button colours: checked = secondaryContainer /
 *              onSecondaryContainer; unchecked = transparent with onSurfaceVariant
 *              content and an outlineVariant stroke. Touch targets are >= 48dp.
 *
 * [toolbarBottom] is the bottom of the whole top chrome (bar + tool row), so
 * the existing fit / pan / insets code in [PageView] is unchanged.
 *
 * All colours come from the Material 3 theme (Theme.Material3.DayNight.NoActionBar);
 * nothing chrome-specific is hard-coded. Ink stays black on cream paper in
 * every theme. Stays under 400 lines (see AGENTS.md rule 3).
 *
 * @param onUndo / onRedo   history actions
 * @param onToolSelected    invoked when the user picks a tool; the host commits
 *                          any open edit first, then switches the tool
 * @param onSaveGallery     export the page to the gallery
 * @param onCopyResults     copy the measurement JSON to the clipboard
 * @param onClear           the host confirms destructiveness (MaterialAlertDialog)
 *                          and then clears the page
 */
class AppChrome @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onUndo: () -> Unit = {},
    private val onRedo: () -> Unit = {},
    private val onToolSelected: (Tool) -> Unit = {},
    private val onSaveGallery: () -> Unit = {},
    private val onCopyResults: () -> Unit = {},
    private val onClear: () -> Unit = {}
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density: Float = context.resources.displayMetrics.density

    /** Bottom of the whole top chrome, in view pixels. */
    val toolbarBottom: Int
        get() = barHeight + toolRowHeight

    private val barHeight: Int
        get() = context.resources.getDimension(R.dimen.chrome_bar_height).toInt()
    private val toolRowHeight: Int
        get() = context.resources.getDimension(R.dimen.chrome_tool_row_height).toInt()
    private val touchTarget: Int
        get() = context.resources.getDimension(R.dimen.chrome_button_touch_target).toInt()

    /** Undo / Redo icon buttons (exposed for state refresh). */
    val undoButton: MaterialButton
    val redoButton: MaterialButton

    /** Tool toggle group (exposed so the host can reflect programmatic tool changes). */
    val toolGroup: MaterialButtonToggleGroup

    private lateinit var overflow: MaterialButton

    init {
        orientation = VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        // Consume touches anywhere on the chrome (including non-interactive
        // regions like the spacer and the capsule padding) so they never
        // fall through to the page.
        isClickable = true

        // ---- top bar -------------------------------------------------------
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, barHeight)
            // MaterialToolbar-style: theme surface background, no shadow.
            // Resolved at runtime so light and dark themes both apply.
            setBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface))
            setPadding(dpToPx(8), 0, dpToPx(8), 0)
        }

        undoButton = iconButton(context.getString(R.string.content_desc_undo), R.drawable.ic_undo) { onUndo() }
        redoButton = iconButton(context.getString(R.string.content_desc_redo), R.drawable.ic_redo) { onRedo() }
        bar.addView(undoButton)
        bar.addView(redoButton)

        // Spacer pushes the overflow to the right edge.
        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT).apply { weight = 1f }
        }
        bar.addView(spacer)

        overflow = iconButton(context.getString(R.string.content_desc_more), R.drawable.ic_more_vert) { showOverflowMenu() }
        bar.addView(overflow)
        addView(bar)

        // ---- tool row (floating segmented capsule) --------------------------
        toolGroup = MaterialButtonToggleGroup(context).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, toolRowHeight).apply {
                leftMargin = dpToPx(16)
                rightMargin = dpToPx(16)
            }
            // Single selection, selection required: exactly one tool is always on.
            isSingleSelection = true
            setSelectionRequired(true)
            background = context.getDrawable(R.drawable.tool_capsule_bg)
            setPadding(dpToPx(4), dpToPx(2), dpToPx(4), dpToPx(2))
            addView(toolButton(R.id.chrome_tool_pen, R.string.toolbar_pen, R.drawable.ic_brush, Tool.PEN, true))
            addView(toolButton(R.id.chrome_tool_eraser, R.string.toolbar_eraser, R.drawable.ic_ink_eraser, Tool.ERASER, false))
            addView(toolButton(R.id.chrome_tool_text, R.string.toolbar_text, R.drawable.ic_text_fields, Tool.TEXT, false))
            addView(toolButton(R.id.chrome_tool_math, R.string.toolbar_math, R.drawable.ic_function, Tool.MATH, false))
            addOnButtonCheckedListener { _, buttonId, isChecked ->
                if (isChecked) {
                    val tool = when (buttonId) {
                        R.id.chrome_tool_pen -> Tool.PEN
                        R.id.chrome_tool_eraser -> Tool.ERASER
                        R.id.chrome_tool_text -> Tool.TEXT
                        R.id.chrome_tool_math -> Tool.MATH
                        else -> Tool.PEN
                    }
                    onToolSelected(tool)
                }
            }
        }
        addView(toolGroup)
    }

    private fun dpToPx(dp: Int): Int = (dp * density).toInt()

    /** Compact M3 IconButton: 48dp touch target, 24dp icon, theme state tints. */
    private fun iconButton(contentDescription: String, iconRes: Int, onClick: (View) -> Unit): MaterialButton {
        // materialIconButtonStyle resolves to Widget.Material3.Button.IconButton in
        // the Material 3 theme; its disabled tint makes disabled Undo/Redo obvious.
        return MaterialButton(context, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            this.contentDescription = contentDescription
            setIconResource(iconRes)
            iconSize = dpToPx(24)
            iconGravity = Gravity.CENTER
            setInsetTop(0)
            setInsetBottom(0)
            minWidth = touchTarget
            minHeight = touchTarget
            setOnClickListener(onClick)
        }
    }

    /**
     * Tool toggle button: icon + label, weighted equally inside the capsule,
     * >= 48dp touch target, segmented-button colours (secondaryContainer when
     * checked, transparent otherwise, outlineVariant stroke in both states).
     */
    private fun toolButton(
        id: Int,
        labelRes: Int,
        iconRes: Int,
        tool: Tool,
        checked: Boolean
    ): MaterialButton {
        return MaterialButton(context).apply {
            this.id = id
            layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT).apply { weight = 1f }
            text = context.getString(labelRes)
            setIconResource(iconRes)
            iconGravity = Gravity.START or Gravity.CENTER_VERTICAL
            iconSize = dpToPx(22)
            iconPadding = dpToPx(6)
            setAllCaps(false)
            setPadding(dpToPx(8), 0, dpToPx(8), 0)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            minWidth = touchTarget
            minHeight = toolRowHeight
            // Segmented-button colours from the theme: checked = secondaryContainer.
            val secondaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer)
            val onSecondary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer)
            val onVariant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
            val outline = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant)
            val checkedState = intArrayOf(android.R.attr.state_checked)
            val normalState = intArrayOf()
            setBackgroundTintList(
                android.content.res.ColorStateList(
                    arrayOf(checkedState, normalState),
                    intArrayOf(secondaryContainer, Color.TRANSPARENT)
                )
            )
            setIconTint(
                android.content.res.ColorStateList(
                    arrayOf(checkedState, normalState),
                    intArrayOf(onSecondary, onVariant)
                )
            )
            setTextColor(
                android.content.res.ColorStateList(
                    arrayOf(checkedState, normalState),
                    intArrayOf(onSecondary, onVariant)
                )
            )
            setStrokeColor(android.content.res.ColorStateList(arrayOf(checkedState, normalState), intArrayOf(outline, outline)))
            setStrokeWidth(dpToPx(1))
            cornerRadius = dpToPx(20)
            setInsetTop(0)
            setInsetBottom(0)
            isCheckable = true
            isChecked = checked
        }
    }

    /** Reflects a programmatic tool change in the toggle group (no callback). */
    fun setTool(tool: Tool) {
        val id = when (tool) {
            Tool.PEN -> R.id.chrome_tool_pen
            Tool.ERASER -> R.id.chrome_tool_eraser
            Tool.TEXT -> R.id.chrome_tool_text
            Tool.MATH -> R.id.chrome_tool_math
        }
        toolGroup.check(id)
    }

    /** Enables/disables the Undo button. */
    fun setCanUndo(canUndo: Boolean) {
        undoButton.isEnabled = canUndo
    }

    /** Enables/disables the Redo button. */
    fun setCanRedo(canRedo: Boolean) {
        redoButton.isEnabled = canRedo
    }

    /**
     * True when (x, y) falls inside the chrome's own bounds in PageView
     * coordinates — such gestures stay with the chrome and never reach the page.
     * A GONE/INVISIBLE chrome never hits.
     */
    fun hits(x: Float, y: Float): Boolean =
        visibility == View.VISIBLE && bottom > top && right > left &&
            rectContains(x, y, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    // ---- overflow menu -----------------------------------------------------

    private fun showOverflowMenu() {
        val menu = PopupMenu(context, overflow)
        menu.inflate(R.menu.overflow_chrome)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_save_gallery -> { onSaveGallery(); true }
                R.id.action_copy_results -> { onCopyResults(); true }
                R.id.action_clear_page -> {
                    confirmClear()
                    true
                }
                else -> false
            }
        }
        menu.show()
    }

    /** Confirms the destructive Clear action, then invokes [onClear]. */
    private fun confirmClear() {
        MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.toolbar_clear))
            .setMessage(context.getString(R.string.dialog_clear_confirm))
            .setPositiveButton(context.getString(android.R.string.ok)) { _, _ -> onClear() }
            .setNegativeButton(context.getString(android.R.string.cancel)) { _, _ -> {} }
            .show()
    }
}
