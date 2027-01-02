package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.PointF
import android.graphics.RectF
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
 * the live stroke outline using shared [StrokeBuilder.buildOutlinePath] geometry
 * (the same pipeline as committed strokes). Captured ink is retained in the front
 * buffer write-once per append; only the predicted tail is refreshed per frame.
 * It never touches Android views or mutable stroke state on the render thread.
 *
 * Clearing the predicted tail erases a rectangle of the front buffer, so captured
 * ink underneath is restored by redrawing exactly the captured batches that
 * intersect the same (identically outset) rectangle, tracked by [CapturedInkTracker].
 * Batch bounds are inflated by the max half width, so curved, self-crossing and
 * long strokes lose no captured pixels. If the transform changed since the ink
 * was drawn, a clipped redraw would land under the wrong matrix, so the surface
 * falls back to a full clear+redraw instead. This is Option B (single buffer,
 * region restoration) chosen over a separate prediction layer (Option A): it
 * touches only the 1-2 most recent batches per cleared tail, adds no second
 * front buffer or z-ordering question, and keeps the retained captured buffer.
 *
 * Render-thread exceptions are caught, reported once via [onFailure], and the
 * surface stays dead for the rest of the process; the integrator switches to the
 * legacy surface.
 *
 * @param transformProvider must reflect the current [ViewTransform] at draw time;
 *   the integrator passes a provider over its live transform so scale/tx/ty are
 *   read at draw time, not captured at construction.
 */
class FrontBufferedLiveSurface @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    override val transformProvider: TransformProvider
) : LiveStrokeSurface {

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

    /** Kept points of the current stroke (page units) — the same kept stream used at commit. Never cleared except on begin/commit/cancel/release. */
    private val capturedPoints = ArrayList<LivePoint>()

    /** Number of captured points already reflected in the front buffer, for incremental redraw. */
    private var lastDrawnCount: Int = 0

    /** Page-space record of the ink batches drawn so far, for restoring captured ink after a tail clear. */
    private val inkTracker = CapturedInkTracker()

    /** Predicted tail points (page-space, width byte 128 = base width), or null. */
    private var predicted: List<LivePoint>? = null

    /** When true, the next render callback clears the front buffer before drawing. */
    private var clearPending = false

    /** Screen-space bounding box of the previously drawn predicted tail (incl. AA margin), cleared before the next tail draw. */
    private var tailScreenBounds: StrokeBounds? = null

    /** Transform the retained front-buffer ink was drawn under; null right after a clear. */
    private var inkStamp: InkTransformStamp? = null

    /** True once a render-thread failure has been reported (dead for rest of process). */
    private var failureReported = false

    /** True when the front buffer has failed; the integrator switches to legacy for the rest of the process. */
    var frontBufferFailed: Boolean = false
        private set

    override var onFailure: ((Throwable) -> Unit)? = null

    /**
     * Guards [capturedPoints], [lastDrawnCount], [inkTracker], [predicted], [clearPending],
     * [tailScreenBounds] and [inkStamp]
     * between UI-thread writes and render-thread reads.
     */
    private val stateLock = Any()

    /** Posts the failure callback to the main thread so the integrator's fallback
     *  (surface switch, Choreographer, view invalidation) never runs on the render thread. */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Reusable clear paint for erasing the previous predicted-tail region (no per-frame allocation).
     *  Used only on the render thread under [stateLock]. */
    private val tailClearPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

    // --- LiveStrokeSurface ---

    override fun begin(pointX: Float, pointY: Float, widthByte: Int) {
        synchronized(stateLock) {
            capturedPoints.clear()
            capturedPoints.add(LivePoint(pointX, pointY, widthByte))
            lastDrawnCount = 0
            inkTracker.clear()
            inkStamp = null
            predicted = null
            tailScreenBounds = null
            clearPending = true
        }
        view.visibility = View.VISIBLE
        view.renderFrontBufferedLayer()
    }

    override fun append(points: List<LivePoint>) {
        if (points.isEmpty()) return
        synchronized(stateLock) {
            capturedPoints.addAll(points)
            // New captured points invalidate any predicted tail (which must connect
            // from the last captured point). The previously rendered predicted pixels
            // are cleared on the next render callback before new captured content is
            // drawn, so old predicted geometry never lingers as ghosts.
            predicted = null
            // NOTE: keep tailScreenBounds so the render thread can clear the old tail
            // region before discarding it. Nulling it here would leave ghost pixels.
        }
        view.renderFrontBufferedLayer()
    }

    override fun setPredicted(predictedPoints: List<LivePoint>?) {
        synchronized(stateLock) {
            // An empty or null tail means "no prediction": clear the tail state.
            predicted = predictedPoints?.takeIf { it.isNotEmpty() }
            // NOTE: deliberately do NOT set clearPending = true. The front buffer
            // retains all previously drawn captured segments; only the predicted
            // tail region is refreshed on the next render callback. This keeps
            // long strokes fully visible while prediction updates.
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
            lastDrawnCount = 0
            inkTracker.clear()
            inkStamp = null
            tailScreenBounds = null
            clearPending = true
        }
        view.visibility = View.GONE
        view.clear()
        view.renderFrontBufferedLayer()
    }

    override fun cancel() {
        // Discard the partial live stroke; clear the front buffer. The renderer's
        // cancelStroke (MAIN lane) discards the partial stroke from the store.
        synchronized(stateLock) {
            predicted = null
            capturedPoints.clear()
            lastDrawnCount = 0
            inkTracker.clear()
            inkStamp = null
            tailScreenBounds = null
            clearPending = true
        }
        view.visibility = View.GONE
        view.clear()
        view.renderFrontBufferedLayer()
    }

    override fun release() {
        // Tears the surface down for detach; clears the front buffer. Reusable on reattach.
        synchronized(stateLock) {
            predicted = null
            capturedPoints.clear()
            lastDrawnCount = 0
            inkTracker.clear()
            inkStamp = null
            tailScreenBounds = null
            clearPending = true
        }
        view.visibility = View.GONE
        view.clear()
        view.renderFrontBufferedLayer()
    }

    // --- Render thread: front buffer layer ---

    private fun drawLayer(canvas: Canvas) {
        synchronized(stateLock) {
            try {
                if (frontBufferFailed) return
                val provider = transformProvider
                val currentStamp = InkTransformStamp.of(provider)
                // Stale retained ink under a changed transform: a clipped partial
                // redraw would land under the wrong matrix, so redraw everything.
                if (inkStamp != null && inkStamp != currentStamp) {
                    clearPending = true
                }

                if (clearPending) {
                    canvas.drawColor(0, PorterDuff.Mode.CLEAR)
                    clearPending = false
                    inkTracker.clear()
                    tailScreenBounds = null
                    drawFullOutline(canvas, provider)
                    lastDrawnCount = capturedPoints.size
                    inkStamp = currentStamp
                } else {
                    // Clear any stale predicted-tail region before redrawing captured
                    // content so old predicted pixels don't linger as ghosts. The
                    // captured ink under the cleared rect is redrawn (restore), so
                    // no captured pixels are lost.
                    if (predicted == null) {
                        clearTailRegion(canvas, provider)
                    }
                    drawIncremental(canvas, provider)
                }

                // Draw the predicted tail on top of the retained buffer. Only the
                // previous tail region is cleared; captured ink under it is restored.
                if (predicted != null) {
                    drawPredictedTail(canvas, provider)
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

    /** Clears the previously drawn predicted-tail region and restores captured ink under it. */
    private fun clearTailRegion(canvas: Canvas, provider: TransformProvider) {
        val bounds = tailScreenBounds ?: return
        val rect = RectF(bounds.minX, bounds.minY, bounds.maxX, bounds.maxY)
        canvas.drawRect(rect, tailClearPaint)
        // Restore captured ink under the cleared rect: redraw every captured batch
        // intersecting it (not only the newest), so historical and self-crossing
        // captured geometry is never lost. The same outset rect is used for the
        // clear, the clip and the page-space tracker query.
        canvas.save()
        canvas.clipRect(rect)
        canvas.translate(provider.tx, provider.ty)
        canvas.scale(provider.scale, provider.scale)
        val pageRect = CapturedInkTracker.screenToPageBounds(bounds, provider.scale, provider.tx, provider.ty)
        for (batch in inkTracker.intersecting(pageRect)) {
            val path = StrokeBuilder.buildOutlinePath(
                batch.points.map { PointF(it.x, it.y) },
                batch.points.map { it.widthByte }
            )
            canvas.drawPath(path, LiveStrokeDrawer.paint)
        }
        canvas.restore()
        tailScreenBounds = null
    }

    /** Draws the full outline from all captured points using shared [StrokeBuilder.buildOutlinePath] — the same geometry as committed strokes. Page units are converted to screen space via [provider] so the live stroke stays under the finger at any zoom/pan. */
    private fun drawFullOutline(canvas: Canvas, provider: TransformProvider) {
        val points = capturedPoints.toList()
        val size = points.size
        // Issue #6: render the initial point explicitly so short strokes and taps
        // are visible immediately, even before the first segment is drawn.
        if (size == 1) {
            LiveStrokeDrawer.drawPoint(
                canvas, points[0].x, points[0].y, points[0].widthByte, provider
            )
        } else {
            val path = StrokeBuilder.buildOutlinePath(
                points.map { PointF(it.x, it.y) },
                points.map { it.widthByte }
            )
            // Apply the page->screen transform so the outline draws in screen space.
            canvas.save()
            canvas.translate(provider.tx, provider.ty)
            canvas.scale(provider.scale, provider.scale)
            canvas.drawPath(path, LiveStrokeDrawer.paint)
            canvas.restore()
        }
        // NOTE: rebuildFull collapses the whole stroke into ONE batch, so after a full
        // redraw a later tail clear redraws the entire stroke (clipped to the small rect).
        // Correct, bounded, and only until the next stroke begins; kept simple on purpose.
        inkTracker.rebuildFull(points)
    }

    /** Draws only newly captured points since [lastDrawnCount], using shared outline geometry. Page units are converted to screen space via [provider]. */
    private fun drawIncremental(canvas: Canvas, provider: TransformProvider) {
        val size = capturedPoints.size
        if (size <= lastDrawnCount) return
        // Build an outline from the new points, including the previous point for
        // continuity at the join. [StrokeBuilder.buildOutlinePath] adds caps at both
        // ends; internal joins between batches use smoothed normals matching
        // committed rendering (see [StrokeOutline.build]).
        val from = if (lastDrawnCount == 0) 0 else lastDrawnCount - 1
        val batch = capturedPoints.subList(from, size).toList()
        val path = StrokeBuilder.buildOutlinePath(
            batch.map { PointF(it.x, it.y) },
            batch.map { it.widthByte }
        )
        canvas.save()
        canvas.translate(provider.tx, provider.ty)
        canvas.scale(provider.scale, provider.scale)
        canvas.drawPath(path, LiveStrokeDrawer.paint)
        canvas.restore()
        // Mirror EXACTLY the batch that was drawn (same carry-over point, same
        // kept sequence and widths) so a later clipped redraw matches the
        // original pixels.
        inkTracker.append(batch)
        lastDrawnCount = size
    }

    /** Draws the predicted tail using the same outline geometry as committed strokes
     *  ([StrokeBuilder.buildOutlinePath]), so a predicted segment transitions smoothly
     *  into captured geometry. Clears only the previous tail's screen region and restores
     *  captured ink underneath. */
    private fun drawPredictedTail(canvas: Canvas, provider: TransformProvider) {
        val tail = predicted ?: return
        if (tail.isEmpty()) return

        // Clear the previous predicted tail region so old tail segments don't
        // linger as ghosting; captured ink underneath is restored by the clear.
        clearTailRegion(canvas, provider)

        val total = capturedPoints.size
        // Build the tail geometry from the last captured point (if any) plus the
        // predicted points, using the same builder as committed strokes so the
        // predicted tail transitions smoothly into captured geometry.
        val pts = ArrayList<PointF>()
        val widths = ArrayList<Int>()
        val tailStart = if (total > 0) capturedPoints[total - 1] else null
        if (tailStart != null) {
            pts.add(PointF(tailStart.x, tailStart.y))
            widths.add(tailStart.widthByte)
        }
        for (p in tail) {
            pts.add(PointF(p.x, p.y))
            widths.add(p.widthByte)
        }

        val path = StrokeBuilder.buildOutlinePath(pts, widths)
        if (!path.isEmpty) {
            // Apply the page->screen transform so the outline draws in screen space.
            canvas.save()
            canvas.translate(provider.tx, provider.ty)
            canvas.scale(provider.scale, provider.scale)
            canvas.drawPath(path, LiveStrokeDrawer.paint)
            canvas.restore()
        }

        // Track the screen-space bounds of the drawn tail (incl. half width and an
        // antialiasing margin) so the next frame can clear exactly this region.
        tailScreenBounds = CapturedInkTracker.tailScreenBounds(
            tailStart, tail, provider.scale, provider.tx, provider.ty,
            TAIL_CLEAR_AA_MARGIN_PX
        )
    }

    companion object {
        /** Antialiasing margin (screen px) added to the tail clear region so AA edge pixels are erased and restored together. */
        const val TAIL_CLEAR_AA_MARGIN_PX: Float = 2f
    }
}
