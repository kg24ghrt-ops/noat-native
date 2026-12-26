package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * The drawing surface of the page view.
 *
 * - Fills the page content rect (the inset-free area).
 * - Touch uses [MotionEvent.getX]/[MotionEvent.getY] — the view's own local
 *   coordinates — never rawX/rawY.
 * - Finished strokes are drawn by the [StrokeRenderer]; the live stroke is
 *   drawn by a sibling [dev.paperlab.noatnative.ink.InProgressStrokesView]
 *   updated through [onLivePointsChanged].
 * - A small measurement overlay (frame times + input-to-render delay) is
 *   drawn on top of the ink.
 */
class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bgPaint = Paint().apply { color = 0xFFF5F5F0.toInt() }
    private val metricsPaint = Paint().apply {
        isAntiAlias = true
        color = 0xFF333333.toInt()
        textSize = 14f
    }

    private var renderer: StrokeRenderer? = null
    private var onLivePointsChanged: ((List<PointF>) -> Unit)? = null

    var frameMetrics: FrameMetrics? = null
        private set
    var inputDelayMs: Long = 0L
        private set

    fun bind(renderer: StrokeRenderer, onLivePointsChanged: (List<PointF>) -> Unit) {
        this.renderer = renderer
        this.onLivePointsChanged = onLivePointsChanged
    }

    fun updateMetrics(metrics: FrameMetrics, inputDelayMs: Long) {
        this.frameMetrics = metrics
        this.inputDelayMs = inputDelayMs
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val r = renderer ?: return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                r.beginStroke(PointF(event.x, event.y), event.eventTime)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                // Coalesce: sample the historical points too for smoother ink.
                val historySize = event.historySize
                for (i in 0 until historySize) {
                    r.addPoint(PointF(event.getHistoricalX(i), event.getHistoricalY(i)))
                }
                r.addPoint(PointF(event.x, event.y))
                onLivePointsChanged?.invoke(r.inProgress)
                true
            }
            MotionEvent.ACTION_UP -> {
                r.addPoint(PointF(event.x, event.y))
                r.commitStroke(event.eventTime)
                onLivePointsChanged?.invoke(r.inProgress)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                r.commitStroke(event.eventTime)
                onLivePointsChanged?.invoke(r.inProgress)
                true
            }
            else -> false
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPaint(bgPaint)
        val r = renderer ?: return
        r.drawFinished(canvas)
        // Live stroke is drawn by the sibling InProgressStrokesView.

        val m = frameMetrics
        if (m != null) {
            val text = buildString {
                append("frames p50/p90/p99/worst (ms): ")
                append(m.p50Ms).append('/').append(m.p90Ms).append('/').append(m.p99Ms)
                append('/').append(m.worstMs)
                append("  input->render: ").append(inputDelayMs).append(" ms")
                append("  frames: ").append(m.frameCount)
            }
            canvas.drawText(text, 8f, 24f, metricsPaint)
        }
    }
}
