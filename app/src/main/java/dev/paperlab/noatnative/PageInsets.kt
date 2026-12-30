package dev.paperlab.noatnative

import androidx.core.view.WindowInsetsCompat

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
 */
class PageInsets(
    private val view: PageView,
    private val touchController: PageTouchController,
    private val editController: TextEditController
) {
    /** Last seen IME bottom inset (px); detects the keyboard being dismissed. */
    private var lastImeBottom = 0

    /** Handles one window-insets dispatch (called from the PageView insets listener). */
    fun apply(insets: WindowInsetsCompat) {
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

    /**
     * Pans the transform (clamped; marks it user-owned) so the baseline of
     * ruled line [lineIndex] is visible with a margin above the keyboard (the
     * bottom padding includes the IME). For math edits [extraTopPt] (the
     * formula box's height above the baseline, page units) is added to the
     * top margin so the whole box, not just its baseline, stays visible.
     * No-op when already visible.
     */
    fun ensureLineVisible(lineIndex: Int, extraTopPt: Float) {
        val marginPx = EDIT_LINE_MARGIN_DP * view.resources.displayMetrics.density
        val topScreen = view.toolbarBottom + marginPx + extraTopPt * view.transform.scale
        val moved = view.transform.panYToBand(
            baselineY(lineIndex),
            topScreen,
            view.viewportHeight.toFloat() - marginPx
        )
        if (!moved) return
        view.transform.clamp(
            view.viewportWidth.toFloat(),
            view.viewportHeight.toFloat(),
            view.toolbarBottom.toFloat()
        )
        view.applyTransform()
        view.transform.userTransformed = true
    }
}

/** Margin (dp) kept around the edited line when panning it above the keyboard. */
private const val EDIT_LINE_MARGIN_DP: Float = 12f