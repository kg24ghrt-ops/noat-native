package dev.paperlab.noatnative

import android.graphics.PointF
import android.view.MotionEvent
import android.view.ViewConfiguration

/**
 * Touch handling for [PageView]: an explicit gesture state machine.
 *
 * States:
 * - [State.IDLE] — no fingers down.
 * - [State.SINGLE] — one finger drawing (pen), erasing, or a pending TEXT tap.
 * - [State.MULTI] — two or more fingers: two-finger zoom/pan only. Pen and
 *   eraser input is ignored until the last finger is lifted
 *   ([MotionEvent.ACTION_UP] / [MotionEvent.ACTION_CANCEL]). Nothing is ever
 *   committed from [State.MULTI]. Two-finger zoom/pan keeps working while a
 *   text edit is open.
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
    private val liveController: LiveStrokeController,
    private val host: PageView,
    private val textTool: TextEditController,
) {
    enum class State { IDLE, SINGLE, MULTI }

    private var state = State.IDLE
    private val twoFinger = TwoFingerGesture()
    private var prevFocal: TwoFingerGesture.FocalSpan? = null

    /** True when the current single-finger gesture began on the sheet (stroke or erase started). */
    private var active = false

    /** Number of KEPT live points already handed to the live surface this stroke. The live surface renders the same kept stream used at commit, so this counts kept points, not raw MotionEvent points. */
    private var liveKeptPointCount = 0

    /** Last captured PEN point (page units), used to record ACTION_CANCEL on gesture cancellation. */
    private var lastLiveX = 0f
    private var lastLiveY = 0f

    /** The active tool; set by PageView when the toolbar cycles it. */
    var tool: Tool = Tool.PEN
    var eraserRadiusPageUnits: Float = 0f

    /** Padding of the page view (system bars); subtracted from touch coordinates. */
    var paddingLeft: Int = 0
    var paddingTop: Int = 0

    // TEXT-tool tap detection: a tap is a single-finger press that moved less
    // than touch slop and lasted less than TAP_MAX_DURATION_MS.
    private var textTapDownX = 0f
    private var textTapDownY = 0f
    private var textTapMoved = false

    /** Tap/drag/long-press selection inside an open draft (TEXT/MATH tools). */
    private val draftGesture = DraftSelectionGesture(textTool) {
        canvas.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    private val tapSlopPx: Float
        get() = ViewConfiguration.get(host.context).scaledTouchSlop.toFloat()

    /** Touch slop expressed in page units (the space gestures are decided in). */
    private fun slopPageUnits(): Float = tapSlopPx / transform.scale

    private fun pageOf(x: Float, y: Float): ViewTransform.PagePos =
        transform.screenToPage(x - paddingLeft, y - paddingTop)

    private fun pageOf(event: MotionEvent, index: Int): ViewTransform.PagePos =
        pageOf(event.getX(index), event.getY(index))

    private fun pageOfHistorical(event: MotionEvent, index: Int): ViewTransform.PagePos =
        pageOf(event.getHistoricalX(index), event.getHistoricalY(index))

    /**
     * Converts touch events into drawing, erasing, TEXT taps, or two-finger
     * zoom/pan. Returns true (the view consumes all touch events).
     */
    fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                // ACTION_DOWN always carries a single pointer: start a single
                // finger gesture (pen, eraser or pending TEXT tap). A second
                // finger arriving later moves the machine into MULTI via
                // ACTION_POINTER_DOWN.
                state = State.SINGLE
                beginSingle(event, 0)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (state == State.SINGLE) {
                    // A second finger down while drawing: discard the live
                    // stroke (or pending erase) and switch to two-finger mode.
                    cancelCurrent(event.eventTime)
                    active = false
                    state = State.MULTI
                    liveKeptPointCount = 0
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
                cancelCurrent(event.eventTime)
                active = false
                state = State.IDLE
                prevFocal = null
                return true
            }
        }
        return true
    }

    private fun beginSingle(event: MotionEvent, index: Int) {
        if (tool == Tool.TEXT || tool == Tool.MATH) {
            // Down inside the open draft: the draft selection gesture owns
            // this press (tap places the caret, drag selects, long-press
            // selects the word). Everything else stays a tap decided on up.
            val page = pageOf(event, index)
            val bounds = textTool.draftHitBounds()
            if (bounds != null && canvas.onSheet(page.x, page.y)
                && rectContains(page.x, page.y, bounds.minX, bounds.minY, bounds.maxX, bounds.maxY)
            ) {
                draftGesture.onDown(page.x, page.y, event.eventTime)
            }
            active = true
            textTapDownX = event.getX(index)
            textTapDownY = event.getY(index)
            textTapMoved = false
            return
        }
        val page = pageOf(event, index)
        if (!canvas.onSheet(page.x, page.y)) return
        active = true
        if (tool == Tool.ERASER) {
            canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits)
            canvas.previousEraserPoint = PointF(page.x, page.y)
        } else {
            renderer.beginStroke(PointF(page.x, page.y), event.eventTime)
            // Feed the live surface: first point with its F1 speed-width byte.
            val firstByte = (renderer as? CanvasStrokeRenderer)?.keptPointsInRange(0, 1)?.firstOrNull()?.widthByte
                ?: SpeedWidth.BASE_BYTE
            liveController.beginStroke(page.x, page.y, firstByte)
            liveController.recordPoint(event.eventTime, page.x, page.y, MotionEvent.ACTION_DOWN)
            liveKeptPointCount = 1
            lastLiveX = page.x
            lastLiveY = page.y
            canvas.onLivePathChanged()
        }
    }

    private fun moveSingle(event: MotionEvent) {
        if (!active) return

        when (tool) {
            Tool.TEXT, Tool.MATH -> {
                if (draftGesture.inProgress) {
                    val cp = pageOf(event, 0)
                    draftGesture.onMove(cp.x, cp.y, event.eventTime, slopPageUnits())
                    return
                }
                // One-finger drag outside the draft does nothing in the TEXT /
                // MATH tool; only track whether the press moved past touch
                // slop (tap vs drag).
                if (!textTapMoved) {
                    val dx = event.getX(0) - textTapDownX
                    val dy = event.getY(0) - textTapDownY
                    val slop = tapSlopPx
                    if (dx * dx + dy * dy > slop * slop) textTapMoved = true
                }
            }
            Tool.ERASER -> {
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
            }
            Tool.PEN -> {
                val keptStart = liveKeptPointCount
                for (i in 0 until event.historySize) {
                    val hp = pageOfHistorical(event, i)
                    renderer.addPoint(PointF(hp.x, hp.y), event.getHistoricalEventTime(i))
                    liveController.recordPoint(event.getHistoricalEventTime(i), hp.x, hp.y, MotionEvent.ACTION_MOVE)
                    lastLiveX = hp.x
                    lastLiveY = hp.y
                }
                val cp = pageOf(event, 0)
                renderer.addPoint(PointF(cp.x, cp.y), event.eventTime)
                liveController.recordPoint(event.eventTime, cp.x, cp.y, MotionEvent.ACTION_MOVE)
                lastLiveX = cp.x
                lastLiveY = cp.y
                // Feed the live surface only the newly KEPT segments — the same
                // stream the commit path builds from, so the stroke does not
                // change shape on lift. Points rejected by simplification are
                // not fed to the surface.
                val canvasRenderer = renderer as? CanvasStrokeRenderer
                val keptNow = canvasRenderer?.keptPointCount ?: keptStart
                val newPoints = canvasRenderer?.keptPointsInRange(keptStart, keptNow) ?: emptyList()
                liveKeptPointCount = keptNow
                liveController.appendPoints(newPoints)
                canvas.onLivePathChanged()
            }
        }
    }

    private fun endSingle(event: MotionEvent) {
        val wasActive = active
        active = false
        if (!wasActive) return

        when (tool) {
            Tool.TEXT, Tool.MATH -> {
                if (draftGesture.inProgress) {
                    draftGesture.onUp()
                    return
                }
                handleTextTapUp(event)
            }
            Tool.ERASER -> {
                val page = pageOf(event, 0)
                canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits)
                renderer.completeErase()
                canvas.onHistoryChanged()
                canvas.previousEraserPoint = null
                canvas.invalidate()
                liveView.clearLiveStroke()
            }
            Tool.PEN -> {
                val page = pageOf(event, 0)
                // Always commit even if the finger lifted off the sheet; off-sheet
                // points are clipped on draw. Never leave an in-progress stroke
                // uncommitted and uncancelled.
                renderer.addPoint(PointF(page.x, page.y), event.eventTime)
                liveController.recordPoint(event.eventTime, page.x, page.y, MotionEvent.ACTION_UP)
                lastLiveX = page.x
                lastLiveY = page.y
                // Feed the live surface the final ACTION_UP point exactly as the
                // kept filter accepted it — remaining consistent with the committed
                // stream (a sub-tolerance up-point is rejected by both).
                val canvasRenderer = renderer as? CanvasStrokeRenderer
                val keptNow = canvasRenderer?.keptPointCount ?: liveKeptPointCount
                val finalPoints = canvasRenderer?.keptPointsInRange(liveKeptPointCount, keptNow) ?: emptyList()
                liveKeptPointCount = keptNow
                liveController.appendPoints(finalPoints)
                renderer.commitStroke(event.eventTime)
                liveController.commitStroke()
                liveKeptPointCount = 0
                canvas.onLivePathChanged()
                canvas.onHistoryChanged()
                canvas.invalidate()
                liveView.clearLiveStroke()
            }
        }
    }

    /**
     * TEXT tool finger-up: a tap (moved less than touch slop, short press) on
     * the sheet starts or switches a text edit via the host; a tap off the
     * sheet does nothing but still ends an open edit (the host commits it).
     * Drags do nothing.
     */
    private fun handleTextTapUp(event: MotionEvent) {
        val isTap = !textTapMoved && (event.eventTime - event.downTime) <= TAP_MAX_DURATION_MS
        if (!isTap) return
        val page = pageOf(event, 0)
        if (canvas.onSheet(page.x, page.y)) {
            textTool.handleTextTap(page.x, page.y, tool)
        } else {
            textTool.handleTextTapOffSheet()
        }
    }

    /**
     * Discards the in-progress stroke or pending erase. For an erased drag,
     * restores the erased strokes and text (revealing them again via the
     * canvas invalidation helpers). Clears the live stroke and invalidates
     * both views.
     */
    private fun cancelCurrent(eventTimeMs: Long) {
        draftGesture.reset()
        when (tool) {
            Tool.ERASER -> {
                val restored = renderer.cancelErase()
                canvas.invalidateStrokes(restored.strokes)
                canvas.invalidateTexts(restored.texts)
            }
            Tool.PEN -> {
                renderer.cancelStroke()
                // Report the cancellation to the predictor so it drops its
                // gesture state instead of treating the stroke as ongoing.
                liveController.recordPoint(eventTimeMs, lastLiveX, lastLiveY, MotionEvent.ACTION_CANCEL)
            }
            Tool.TEXT, Tool.MATH -> {} // nothing is in progress in the TEXT / MATH tool
        }
        liveController.cancelStroke()
        liveKeptPointCount = 0
        lastLiveX = 0f
        lastLiveY = 0f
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

    private companion object {
        /** A press shorter than this (ms) counts as a tap. */
        const val TAP_MAX_DURATION_MS: Long = 250L
    }
}
