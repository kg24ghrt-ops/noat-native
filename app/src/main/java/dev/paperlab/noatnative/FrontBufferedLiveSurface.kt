package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.graphics.lowlatency.LowLatencyCanvasView

/**
 * Front-buffered live-stroke surface for API 29+: renders the in-progress stroke
 * into a [LowLatencyCanvasView] front buffer so it appears under the finger with
 * minimal latency.
 *
 * [LowLatencyCanvasView] is final, so this class implements [LiveStrokeSurface] by
 * composition: it owns a [LowLatencyCanvasView] exposed via [view], which the
 * integrator places exactly where [LiveStrokeView] (liveView) goes — same size
 * ([MATCH_PARENT]), transparent (no background), not hit-testable (touches still
 * reach [PageView]; PageView intercepts sheet touch). The render callback draws
 * ONLY the segments added since the last call, polled from [LiveSegmentQueue],
 * converted from page space to screen space at draw time via [transformProvider]
 * (the current [ViewTransform]). It never touches Android views or mutable stroke
 * state on the render thread.
 *
 * The shared [LiveStrokeDrawer] holds one reusable [Path]/[Paint] for the render
 * callback (no per-frame allocation). Render-thread exceptions are caught,
 * reported once via [onFailure], and the surface stays dead for the rest of the
 * process; the integrator switches to the legacy surface.
 *
 * @param transformProvider must reflect the current [ViewTransform] at draw time;
 *   the integrator passes a provider over its live transform so scale/tx/ty are
 *   read at draw time, not captured at construction.
 * @param queue the [LiveSegmentQueue] the UI thread offers page-space [PageSegment]s
 *   to and the render thread drains in order.
 */
class FrontBufferedLiveSurface @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    override val transformProvider: TransformProvider,
    private val queue: LiveSegmentQueue = LiveSegmentQueue(DEFAULT_QUEUE_CAPACITY)
) : LiveStrokeSurface {

    private companion object {
        const val DEFAULT_QUEUE_CAPACITY: Int = 256
        const val MAX_RECENT_POINTS: Int = PredictionWindow.DEFAULT_MAX_RECENT_POINTS
        const val MAX_TAIL_POINTS: Int = PredictionWindow.DEFAULT_MAX_TAIL_POINTS
    }

    /** The [LowLatencyCanvasView] to place in the view hierarchy (where liveView goes). */
    internal val view: LowLatencyCanvasView = LowLatencyCanvasView(context, attrs, defStyleAttr).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        isClickable = false
        isFocusable = false
        setRenderCallback(object : LowLatencyCanvasView.Callback {
            override fun onDrawFrontBufferedLayer(canvas: Canvas, width: Int, height: Int) {
                drawLayer(canvas)
            }
            override fun onRedrawRequested(canvas: Canvas, width: Int, height: Int) {}
        })
    }

    /** Captured points of the current stroke: FloatArray(x, y, widthByte), page units. */
    private val capturedPoints = ArrayList<FloatArray>()

    /** Predicted tail points (page-space, width byte 128 = base width), or null. */
    private var predicted: List<FloatArray>? = null

    /** When true, the next render callback clears the front buffer before drawing. */
    private var clearPending = false

    /** True once a render-thread failure has been reported (dead for rest of process). */
    private var failureReported = false

    /** True when the front buffer has failed; the integrator switches to legacy for the rest of the process. */
    var frontBufferFailed: Boolean = false
        private set

    override var onFailure: ((Throwable) -> Unit)? = null

    /** Guards [capturedPoints], [predicted] and [clearPending] between UI-thread writes and render-thread reads. */
    private val stateLock = Any()

    /** Posts the failure callback to the main thread so the integrator's fallback
     *  (surface switch, Choreographer, view invalidation) never runs on the render thread. */
    private val mainHandler = Handler(Looper.getMainLooper())

    // --- LiveStrokeSurface ---

    override fun begin(pointX: Float, pointY: Float, widthByte: Int) {
        synchronized(stateLock) {
            capturedPoints.clear()
            capturedPoints.add(floatArrayOf(pointX, pointY, widthByte.toFloat()))
            queue.clear()
            predicted = null
            clearPending = true
        }
        view.renderFrontBufferedLayer()
    }

    override fun append(points: List<FloatArray>) {
        synchronized(stateLock) {
            // Append the newly captured points (each: x, y, widthByte) to our
            // accumulated captured list; the render callback draws only the
            // segments added since the last call, drained from the queue.
            val prevSize = capturedPoints.size
            capturedPoints.addAll(points)
            val last = capturedPoints.size
            val first = prevSize.coerceAtLeast(0).coerceAtMost(last)
            // Offer segments for the newly added points to the queue (UI thread adds,
            // render thread drains in order). Each segment carries its end-point
            // width bytes so the render thread draws variable width without BASE_BYTE.
            if (first > 0 && first < last) {
                queue.offer(seg(capturedPoints[first - 1], capturedPoints[first]))
            }
            for (i in first + 1 until last) {
                queue.offer(seg(capturedPoints[i - 1], capturedPoints[i]))
            }
        }
        view.renderFrontBufferedLayer()
    }

    override fun setPredicted(predictedPoints: List<FloatArray>?) {
        synchronized(stateLock) {
            predicted = predictedPoints
            clearPending = true
        }
        view.renderFrontBufferedLayer()
    }

    override fun commit() {
        // Hand the finished stroke over: clear the front buffer so the live stroke
        // does not persist or double. The finished stroke is drawn by the normal view
        // (InkCanvasView / CanvasStrokeRenderer.drawFinished) in the same frame.
        synchronized(stateLock) {
            predicted = null
            capturedPoints.clear()
            queue.clear()
            clearPending = true
        }
        view.clear()
        view.renderFrontBufferedLayer()
    }

    override fun cancel() {
        // Discard the partial live stroke; clear the front buffer. The renderer's
        // cancelStroke (MAIN lane) discards the partial stroke from the store.
        synchronized(stateLock) {
            predicted = null
            capturedPoints.clear()
            queue.clear()
            clearPending = true
        }
        view.clear()
        view.renderFrontBufferedLayer()
    }

    override fun release() {
        // Tears the surface down for detach; clears the front buffer. Reusable on reattach.
        synchronized(stateLock) {
            predicted = null
            capturedPoints.clear()
            queue.clear()
            clearPending = true
        }
        view.clear()
        view.renderFrontBufferedLayer()
    }

    // --- Render thread: front buffer layer ---

    private fun drawLayer(canvas: Canvas) {
        synchronized(stateLock) {
            try {
                if (frontBufferFailed) return
                if (clearPending) {
                    canvas.drawColor(0, PorterDuff.Mode.CLEAR)
                    clearPending = false
                }
                val provider = transformProvider
                if (predicted != null) {
                    drawPredicted(canvas, provider)
                } else {
                    drainQueue(canvas, provider)
                }
            } catch (t: Throwable) {
                // Nothing throws on the render thread: report once on the main thread,
                // stay dead for the rest of the process; the integrator switches to
                // the legacy surface. Posting to main keeps Choreographer/view calls
                // in switchToLegacy off the render thread.
                if (!failureReported) {
                    failureReported = true
                    frontBufferFailed = true
                    val callback = onFailure
                    if (callback != null) {
                        mainHandler.post { callback(t) }
                    }
                }
            }
        }
    }

    /** Draws only the segments added since the last call, polled from the queue. */
    private fun drainQueue(canvas: Canvas, provider: TransformProvider) {
        while (true) {
            val seg = queue.poll() ?: break
            LiveStrokeDrawer.drawSegment(
                canvas, seg.startX, seg.startY, seg.endX, seg.endY,
                seg.startWidth, seg.endWidth, provider
            )
        }
    }

    /** Clears the front buffer and redraws the bounded recent window plus the predicted tail. */
    private fun drawPredicted(canvas: Canvas, provider: TransformProvider) {
        val total = capturedPoints.size
        val window = PredictionWindow.select(total, MAX_RECENT_POINTS, MAX_TAIL_POINTS)
        val from = window.recentFrom
        val to = from + window.recentCount
        // Connecting segment into the window.
        if (from > 0 && from < total) {
            drawSeg(canvas, capturedPoints[from - 1], capturedPoints[from], provider)
        }
        for (i in from + 1 until to) {
            drawSeg(canvas, capturedPoints[i - 1], capturedPoints[i], provider)
        }
        // Predicted tail (bounded), width byte 128 = base width.
        val tail = predicted ?: emptyList()
        var prev: FloatArray? = if (total > 0) capturedPoints[total - 1] else null
        for (i in 0 until window.tailCount) {
            if (i >= tail.size) break
            val p = tail[i]
            if (prev != null) {
                drawSeg(canvas, prev, p, provider)
            }
            prev = p
        }
    }

    private fun drawSeg(canvas: Canvas, p0: FloatArray, p1: FloatArray, provider: TransformProvider) {
        LiveStrokeDrawer.drawSegment(
            canvas, p0[0], p0[1], p1[0], p1[1],
            p0[2].toInt(), p1[2].toInt(), provider
        )
    }

    private fun seg(p0: FloatArray, p1: FloatArray): PageSegment =
        PageSegment(p0[0], p0[1], p1[0], p1[1], p0[2].toInt(), p1[2].toInt())
}
