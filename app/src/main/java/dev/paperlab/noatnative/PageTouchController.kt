package dev.paperlab.noatnative

import android.graphics.PointF
import android.view.MotionEvent

/**
 * Touch handling for [PageView]: an explicit gesture state machine.
 *
 * States:
 * - [State.IDLE] — no fingers down.
 * - [State.SINGLE] — one finger drawing (pen) or erasing.
 * - [State.MULTI] — two or more fingers: two-finger zoom/pan only. Pen and
 *   eraser input is ignored until the last finger is lifted
 *   ([MotionEvent.ACTION_UP] / [MotionEvent.ACTION_CANCEL]). Nothing is ever
 *   committed from [State.MULTI].
 *
 * Touch coordinates are converted from view (screen) space to page space via
 * [ViewTransform.screenToPage] after subtracting the page padding, so ink
 * lands under the finger even when system bars inset the content.
 *
 * [host] ([PageView]) owns the transform, invalidation and autosave: the
 * controller reports zoom/pan and restoration requests, and [PageView] applies
 * them.
 */
class PageTouchController(
    private val transform: ViewTransform,
    private val canvas: InkCanvasView,
    private val renderer: StrokeRenderer,
    private val liveView: LiveStrokeView,
    private val host: PageView,
) {
    enum class State { IDLE, SINGLE, MULTI }

    private var state = State.IDLE
    private val twoFinger = TwoFingerGesture()
    private var prevFocal: TwoFingerGesture.FocalSpan? = null

    /** True when the current single-finger gesture began on the sheet (stroke or erase started). */
    private var active = false

    var eraserMode: Boolean = false
    var eraserRadiusPageUnits: Float = 0f

    /** Padding of the page view (system bars); subtracted from touch coordinates. */
    var paddingLeft: Int = 0
    var paddingTop: Int = 0

    private fun pageOf(x: Float, y: Float): ViewTransform.PagePos =
        transform.screenToPage(x - paddingLeft, y - paddingTop)

    private fun pageOf(event: MotionEvent, index: Int): ViewTransform.PagePos =
        pageOf(event.getX(index), event.getY(index))

    private fun pageOfHistorical(event: MotionEvent, index: Int): ViewTransform.PagePos =
        pageOf(event.getHistoricalX(index), event.getHistoricalY(index))

    /**
     * Converts touch events into drawing, erasing, or two-finger zoom/pan.
     * Returns true (the view consumes all touch events).
     */
    fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                // ACTION_DOWN always carries a single pointer: start a single
                // finger gesture (pen or eraser). A second finger arriving
                // later moves the machine into MULTI via ACTION_POINTER_DOWN.
                state = State.SINGLE
                beginSingle(event, 0)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (state == State.SINGLE) {
                    // A second finger down while drawing: discard the live
                    // stroke (or pending erase) and switch to two-finger mode.
                    cancelCurrent()
                    active = false
                    state = State.MULTI
                }
                // Re-baseline so the first two-finger move does not jump.
                prevFocal = baseline(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                when (state) {
                    State.MULTI -> moveMulti(event)
                    State.SINGLE -> moveSingle(event)
                    State.IDLE -> {}
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (state == State.MULTI && event.pointerCount >= 2) {
                    // Re-baseline on the remaining pointers so there is no jump.
                    prevFocal = baseline(event)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (state == State.MULTI) {
                    // Lifted the last finger while in multi: nothing is committed.
                    state = State.IDLE
                    prevFocal = null
                    return true
                }
                endSingle(event)
                state = State.IDLE
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (state == State.MULTI) {
                    state = State.IDLE
                    prevFocal = null
                    return true
                }
                cancelCurrent()
                active = false
                state = State.IDLE
                prevFocal = null
                return true
            }
        }
        return true
    }

    private fun beginSingle(event: MotionEvent, index: Int) {
        val page = pageOf(event, index)
        if (!canvas.onSheet(page.x, page.y)) return
        active = true
        if (eraserMode) {
            canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits)
            canvas.previousEraserPoint = PointF(page.x, page.y)
        } else {
            renderer.beginStroke(PointF(page.x, page.y), event.eventTime)
            canvas.onLivePathChanged()
        }
    }

    private fun moveSingle(event: MotionEvent) {
        if (!active) return

        if (eraserMode) {
            val radius = eraserRadiusPageUnits
            var px = canvas.previousEraserPoint?.x
            var py = canvas.previousEraserPoint?.y
            for (i in 0 until event.historySize) {
                val hp = pageOfHistorical(event, i)
                if (px != null) canvas.eraseAlongPath(px, py!!, hp.x, hp.y, radius)
                canvas.eraseUnder(hp.x, hp.y, radius)
                px = hp.x
                py = hp.y
            }
            val cp = pageOf(event, 0)
            if (px != null) canvas.eraseAlongPath(px, py!!, cp.x, cp.y, radius)
            canvas.eraseUnder(cp.x, cp.y, radius)
            canvas.previousEraserPoint = PointF(cp.x, cp.y)
        } else {
            for (i in 0 until event.historySize) {
                val hp = pageOfHistorical(event, i)
                renderer.addPoint(PointF(hp.x, hp.y))
            }
            val cp = pageOf(event, 0)
            renderer.addPoint(PointF(cp.x, cp.y))
            canvas.onLivePathChanged()
        }
    }

    private fun endSingle(event: MotionEvent) {
        val wasActive = active
        active = false
        if (!wasActive) return

        val page = pageOf(event, 0)
        if (eraserMode) {
            canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits)
            renderer.completeErase()
            canvas.onHistoryChanged()
            canvas.previousEraserPoint = null
            canvas.invalidate()
            liveView.clearLiveStroke()
        } else {
            // Always commit even if the finger lifted off the sheet; off-sheet
            // points are clipped on draw. Never leave an in-progress stroke
            // uncommitted and uncancelled.
            renderer.addPoint(PointF(page.x, page.y))
            renderer.commitStroke(event.eventTime)
            canvas.onLivePathChanged()
            canvas.onHistoryChanged()
            canvas.invalidate()
            liveView.clearLiveStroke()
        }
    }

    /**
     * Discards the in-progress stroke or pending erase. For an erased drag,
     * restores the erased strokes (via [host.invalidateChanged]) so they are
     * revealed again. Clears the live stroke and invalidates both views.
     */
    private fun cancelCurrent() {
        if (eraserMode) {
            val restored = renderer.cancelErase()
            if (restored.strokes.isNotEmpty()) {
                host.invalidateChanged(restored.strokes.toTypedArray())
            }
            host.invalidateTextBounds(restored.texts)
        } else {
            renderer.cancelStroke()
        }
        liveView.clearLiveStroke()
        canvas.invalidate()
    }

    private fun moveMulti(event: MotionEvent) {
        // Two-finger zoom/pan only. Ignore when fewer than two pointers remain.
        if (event.pointerCount < 2) return
        val current = baseline(event)
        val previous = prevFocal ?: current
        // A zero previous span would divide by zero; treat it as "no zoom".
        if (previous.span <= 0f) {
            prevFocal = current
            return
        }
        val factor = current.span / previous.span
        // Zoom around the PREVIOUS focal, then pan by (current - previous) so
        // the page point under the previous focal ends up under the current focal.
        host.zoomAndPan(
            previous.focalX, previous.focalY,
            current.focalX - previous.focalX, current.focalY - previous.focalY,
            factor
        )
        prevFocal = current
    }

    private fun baseline(event: MotionEvent): TwoFingerGesture.FocalSpan {
        return twoFinger.focalSpan(
            event.getX(0) - paddingLeft, event.getY(0) - paddingTop,
            event.getX(1) - paddingLeft, event.getY(1) - paddingTop
        )
    }
}
