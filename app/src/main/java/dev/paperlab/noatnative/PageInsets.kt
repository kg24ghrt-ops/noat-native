package dev.paperlab.noatnative

import android.view.View
import androidx.core.view.WindowInsetsCompat
import dev.paperlab.noatnative.math.MathPaletteController

/**
 * Window-inset handling for [PageView], extracted to keep PageView under
 * 350 lines (pure refactor, no behavior change):
 *
 * - bottom padding = max(system bars, IME) so the viewport shrinks above the
 *   keyboard; left/top/right padding and the touch-padding offsets follow
 *   the system bars.
 * - while the keyboard is visible, the edited line is panned into view with
 *   a margin (clamped; the transform is marked user-owned).
 * - when the IME inset drops to 0 while editing, the open edit is committed
 *   (the user dismissed the keyboard).
 * - the viewport is re-fit or clamped after every padding change.
 * - while the math palette or TEXT Unicode row is shown, the edited line is
 *   kept fully above it.
 */
class PageInsets(
    private val view: PageView,
    private val touchController: PageTouchController,
    private val editController: TextEditController,
    private val paletteController: MathPaletteController
) {
    /** Last seen IME bottom inset (px); detects the keyboard being dismissed. */
    private var lastImeBottom = 0

    /** Height (px) of the visible math palette or TEXT Unicode row at the bottom edge. */
    private var paletteBottomInsetPx = 0

    /** The visible palette or Unicode row, or null when neither is shown. */
    private fun visiblePaletteOrRow(): View? {
        return if (paletteController.palette.visibility == View.VISIBLE) {
            paletteController.palette
        } else if (paletteController.unicodeRow.visibility == View.VISIBLE) {
            paletteController.unicodeRow
        } else {
            null
        }
    }

    /**
     * Height (px) of the visible palette/Unicode row itself: its own height once laid
     * out, else 0. Unlike view.height - visible.top this excludes the bottom padding
     * (IME or system bars), so the keyboard height is not subtracted twice when the
     * keyboard-top bound is computed.
     */
    private fun paletteBottomInset(): Int {
        val visible = visiblePaletteOrRow() ?: return 0
        return if (visible.width > 0 && visible.height > 0) visible.height else 0
    }

    /** Handles one window-insets dispatch (called from the PageView insets listener). */
    fun apply(insets: WindowInsetsCompat) {
        paletteBottomInsetPx = paletteBottomInset()
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        // Bottom padding = max(system bars, IME): the viewport shrinks above
        // the keyboard so the edited line can stay visible.
        view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, imeBottom))
        touchController.paddingLeft = bars.left
        touchController.paddingTop = bars.top
        if (imeBottom > 0) {
            // Keyboard visible: keep the edited line (for math, the whole
            // formula box) in view with a margin.
            editController.editingLineIndex?.let { line ->
                ensureLineVisible(line, editController.editingMathHeight)
            }
        }
        if (editController.isEditing && lastImeBottom > 0 && imeBottom == 0) {
            // The IME inset dropped to 0 while editing: the user dismissed the
            // keyboard -> commit the open edit.
            view.commitPendingTextEdit()
        }
        lastImeBottom = imeBottom
        // The first onSizeChanged can run before insets set the padding, so
        // fitWidth may have used the wrong viewport. Re-fit or clamp now.
        view.refitOrClamp()
    }

    /** Updates the palette/Unicode row bottom inset and re-pans the edited line so it
     * stays fully above the keyboard and the palette. Called when the palette changes
     * height (category switch, grid toggle) or when it first appears.
     */
    fun setPaletteBottomAndReposition() {
        paletteBottomInsetPx = paletteBottomInset()
        // Do not reposition until the palette/Unicode row has been laid out: while
        // its height is 0 the bottom bound would ignore it entirely, panning the
        // line too low. onHeightChanged re-invokes this once the view has a size.
        if (visiblePaletteOrRow()?.height == 0) return
        repositionEditedLine()
    }

    /** Re-pans the edited line so it stays fully above the keyboard and the palette. */
    private fun repositionEditedLine() {
        if (editController.isEditing) {
            editController.editingLineIndex?.let { line ->
                ensureLineVisible(line, editController.editingMathHeight)
            }
        }
    }

    /**
     * Pans the transform (clamped; marks it user-owned) so the baseline of
     * ruled line [lineIndex] is visible with a margin above the keyboard (the
     * bottom padding includes the IME). For math edits [extraTopPt] (the
     * formula box's height above the baseline, page units) is added to the
     * top margin so the whole box, not just its baseline, stays visible.
     * The edited line stays below the selection action row while it is shown.
     * The edited line must stay above the palette/Unicode row whose height is
     * [paletteBottomInsetPx]. No-op when already visible.
     */
    fun ensureLineVisible(lineIndex: Int, extraTopPt: Float) {
        val marginPx = EDIT_LINE_MARGIN_DP * view.resources.displayMetrics.density
        val contentTop = (view.toolbarBottom + view.actionRowHeightPx).toFloat()
        val topScreen = contentTop + marginPx + extraTopPt * view.transform.scale
        // The edited line must end above the palette/Unicode row: subtract its
        // height from the bottom bound.
        val bottomScreen = bottomScreenPx(
            view.viewportHeight.toFloat(), marginPx, paletteBottomInsetPx.toFloat()
        )
        val moved = view.transform.panYToBand(
            baselineY(lineIndex),
            topScreen,
            bottomScreen
        )
        if (!moved) return
        view.transform.clamp(
            view.viewportWidth.toFloat(),
            view.viewportHeight.toFloat(),
            contentTop
        )
        view.applyTransform()
        view.transform.userTransformed = true
    }
}

/** Margin (dp) kept around the edited line when panning it above the keyboard. */
private const val EDIT_LINE_MARGIN_DP: Float = 12f

/**
 * The bottom bound (in screen px) at which the edited line must end so it stays
 * fully above the keyboard and the palette/Unicode row:
 * viewportHeight minus the line margin minus the palette height.
 * Pure: no Android types, unit-testable on a plain JVM.
 */
fun bottomScreenPx(viewportHeight: Float, marginPx: Float, paletteHeightPx: Float): Float =
    viewportHeight - marginPx - paletteHeightPx