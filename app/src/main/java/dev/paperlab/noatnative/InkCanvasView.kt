package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * The drawing surface of the page view.
 *
 * - Fills the page content rect (the inset-free area).
 * - Touch uses [MotionEvent.getX]/[MotionEvent.getY] — the view's own local
 *   coordinates — never rawX/rawY.
 * - Finished strokes are drawn by the [StrokeRenderer] as retained paths.
 * - The live stroke is drawn by a sibling [LiveStrokeView], driven by
 *   [onLivePathChanged] which runs in the same UI pass as each touch event.
 * - On ACTION_UP/CANCEL the canvas is invalidated in the same pass that
 *   clears the live stroke, so the finished-stroke handoff is a single frame
 *   (no stroke-end flicker).
 * - Measurement text is drawn here only when new frame data is available
 *   (at most once per second from [PageView.startFrameMetrics]); the frame
 *   listener never drives per-frame invalidation of this canvas.
 */
class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onLivePathChanged: () -> Unit = {}
) : View(context, attrs, defStyleAttr) {

    private val bgPaint = Paint().apply { color = 0xFFF5F5F0.toInt() }
    private val metricsPaint = Paint().apply {
        isAntiAlias = true
        color = 0xFF333333.toInt()
        textSize = 14f
    }

    private var renderer: StrokeRenderer? = null

    var metrics: FrameStats? = null
        private set
    var inputDelayMs: Long = 0L
        private set
    var strokeCount: Int = 0
        private set

    /**
     * Bottom of the toolbar overlaying this view (set by [PageView]); the
     * measurement text is drawn below it so the Clear/Copy buttons do not
     * hide it. Zero means the toolbar height is unknown yet and the text is
     * drawn at the top.
     */
    var toolbarBottom: Int = 0

    /** When true, touch erases whole finished strokes instead of drawing ink. */
    var eraserMode: Boolean = false

    /** Called when the finished-stroke history changes (new stroke, undo, redo, erase, clear). */
    var onHistoryChanged: () -> Unit = {}

    fun bind(renderer: StrokeRenderer) {
        this.renderer = renderer
    }

    fun setMetrics(metrics: FrameStats, inputDelayMs: Long, strokeCount: Int) {
        this.metrics = metrics
        this.inputDelayMs = inputDelayMs
        this.strokeCount = strokeCount
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val r = renderer ?: return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (eraserMode) {
                    // No ink is started; just consume so we receive the moves.
                    true
                } else {
                    r.beginStroke(PointF(event.x, event.y), event.eventTime)
                    onLivePathChanged()
                    true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (eraserMode) {
                    // Erase whole strokes under the eraser; invalidate only
                    // their bounds, not the whole view.
                    var removed = false
                    val historySize = event.historySize
                    for (i in 0 until historySize) {
                        removed = removed || eraseUnder(event.getHistoricalX(i), event.getHistoricalY(i))
                    }
                    removed = removed || eraseUnder(event.x, event.y)
                    true
                } else {
                    // Coalesce historical points; no list copies in the touch path.
                    val historySize = event.historySize
                    for (i in 0 until historySize) {
                        r.addPoint(PointF(event.getHistoricalX(i), event.getHistoricalY(i)))
                    }
                    r.addPoint(PointF(event.x, event.y))
                    onLivePathChanged()
                    true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (eraserMode) {
                    // One undoable batch for the whole drag.
                    r.completeErase()
                    onHistoryChanged()
                    true
                } else {
                    r.addPoint(PointF(event.x, event.y))
                    r.commitStroke(event.eventTime)
                    onLivePathChanged()
                    onHistoryChanged() // new finished stroke; redo stack cleared
                    invalidate() // finished stroke + live-stroke clear in one frame
                    true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (eraserMode) {
                    r.completeErase()
                    onHistoryChanged()
                    true
                } else {
                    // A cancelled touch (e.g. system gesture took over) is not a
                    // finished stroke: discard the live path without saving it.
                    r.cancelStroke()
                    onLivePathChanged()
                    invalidate() // finished stroke + live-stroke clear in one frame
                    true
                }
            }
            else -> false
        }
    }

    /**
     * Erases finished strokes within the eraser radius of (x, y) and
     * invalidates only the union of their bounds (expanded by the stroke
     * width).
     */
    private fun eraseUnder(x: Float, y: Float): Boolean {
        val r = renderer ?: return false
        val removed = r.eraseAt(x, y)
        if (removed.isEmpty()) return false
        invalidateStrokes(removed)
        return true
    }

    /**
     * Invalidates the union of [strokes]' bounds, expanded by each stroke's
     * width, so nothing outside the changed region is redrawn.
     */
    private fun invalidateStrokes(strokes: List<FinishedStrokeGeometry>) {
        var first = true
        var left = 0f
        var top = 0f
        var right = 0f
        var bottom = 0f
        for (s in strokes) {
            if (first) {
                left = s.bounds.left - s.width
                top = s.bounds.top - s.width
                right = s.bounds.right + s.width
                bottom = s.bounds.bottom + s.width
                first = false
            } else {
                left = min(left, s.bounds.left - s.width)
                top = min(top, s.bounds.top - s.width)
                right = max(right, s.bounds.right + s.width)
                bottom = max(bottom, s.bounds.bottom + s.width)
            }
        }
        if (!first) invalidate(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPaint(bgPaint)
        renderer?.drawFinished(canvas)
        val m = metrics ?: return
        val text = buildString {
            append("frames p50/p90/p99/worst (ms): ")
            append(m.p50Ms).append('/').append(m.p90Ms).append('/').append(m.p99Ms)
            append('/').append(m.worstMs)
            append("  input->render: ").append(inputDelayMs).append(" ms")
            append("  frames: ").append(m.frameCount)
            append("  jank: ").append(m.jankFrames)
            append("  firstDraw: ").append(m.firstDrawFrameMs)
            append("  strokes: ").append(strokeCount)
        }
        canvas.drawText(text, 8f, (toolbarBottom + 24).toFloat(), metricsPaint)
    }
}
