package dev.paperlab.noatnative

/**
 * One-finger selection gesture against an open TEXT/MATH draft: tap places
 * the caret, drag past touch slop selects from the anchor (the character the
 * gesture started on) to the current position, and a long-press (held without
 * moving) selects the word under the press; dragging after the long-press
 * extends the selection from the anchor. All coordinates in page units.
 *
 * Owned and fed by [PageTouchController]; it never draws and never touches
 * views — the [onLongPress] callback (used for haptic feedback) is supplied
 * by the caller. [reset] cancels an in-progress gesture (e.g. when a second
 * finger arrives and the tool handling switches to two-finger zoom).
 */
class DraftSelectionGesture(
    private val edit: TextEditController,
    private val onLongPress: () -> Unit = {}
) {
    private var anchor = 0
    private var downPageX = 0f
    private var downPageY = 0f
    private var downTime = 0L
    private var moved = false
    private var longPressed = false

    /** True between [onDown] and [onUp]/[reset] for a gesture that began inside the draft. */
    var inProgress: Boolean = false
        private set

    /** ACTION_DOWN inside the draft bounds: places the caret at the hit offset. */
    fun onDown(pageX: Float, pageY: Float, eventTime: Long) {
        inProgress = true
        moved = false
        longPressed = false
        downPageX = pageX
        downPageY = pageY
        downTime = eventTime
        anchor = edit.draftOffsetAtPoint(pageX, pageY)
        edit.collapseCaretAt(anchor)
    }

    /**
     * ACTION_MOVE: past [slopPageUnits] the selection extends from the anchor
     * to the current offset; a hold without movement selects the pressed word
     * once (long-press); after that, dragging extends from the anchor.
     */
    fun onMove(pageX: Float, pageY: Float, eventTime: Long, slopPageUnits: Float) {
        if (!inProgress) return
        if (!moved) {
            val dx = pageX - downPageX
            val dy = pageY - downPageY
            if (dx * dx + dy * dy > slopPageUnits * slopPageUnits) moved = true
        }
        if (!moved && !longPressed && eventTime - downTime >= LONG_PRESS_MS) {
            longPressed = true
            onLongPress()
            edit.selectWordAt(downPageX, downPageY)
            return
        }
        if (moved) {
            edit.extendSelectionTo(pageX, pageY, anchor)
        }
    }

    /** ACTION_UP: ends the gesture. */
    fun onUp() {
        inProgress = false
        moved = false
        longPressed = false
    }

    /** Cancels an in-progress gesture without committing anything. */
    fun reset() = onUp()

    private companion object {
        /** Hold time before the pressed word is selected. */
        const val LONG_PRESS_MS: Long = 500L
    }
}
