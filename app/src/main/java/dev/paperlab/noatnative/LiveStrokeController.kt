package dev.paperlab.noatnative

import android.content.Context
import android.view.Choreographer
import android.view.View

/**
 * Owns the live-stroke surface and the prediction controller for one page view.
 *
 * Selects the surface via [LiveSurfaceSelector] (front-buffered LowLatencyCanvasView on API 29+,
 * legacy path-on-liveView otherwise). If the surface reports [LiveStrokeSurface.onFailure],
 * switches to the legacy surface for the rest of the process without losing the in-progress
 * stroke (callers re-append its points via [replayTo]).
 *
 * Also drives the per-frame prediction loop: [PredictionController.predictOncePerFrame] is
 * called on every Choreographer frame while a stroke is active.
 */
class LiveStrokeController(
    context: Context,
    private val renderer: CanvasStrokeRenderer,
    private val liveView: LiveStrokeView,
    private val transformProvider: TransformProvider,
    /** Optional factory for the front-buffered surface (wired at integration). Settable after construction. */
    var frontBufferSurfaceFactory: ((Context) -> LiveStrokeSurface)? = null
) {
    private val sdkInt = android.os.Build.VERSION.SDK_INT
    private var frontBufferFailed = false
    /** Captured live points handed to the surface this stroke, for replay on failure fallback. */
    private var livePointCount = 0
    /** The current live surface (may be replaced by legacy after a failure). */
    var surface: LiveStrokeSurface

    /** The prediction controller (killed by ENABLE_PREDICTION). */
    var prediction: PredictionController

    private var frameCallback: Choreographer.FrameCallback? = null
    private var active = false

    init {
        surface = createSurface(sdkInt, frontBufferFailed, context)
        surface.onFailure = { throwable -> switchToLegacy(context) }
        prediction = PredictionController(
            MotionEventPredictionEngine(liveView, transformProvider),
            surface
        )
    }

    private fun createSurface(
        sdkInt: Int,
        failed: Boolean,
        context: Context
    ): LiveStrokeSurface {
        val kind = LiveSurfaceSelector.select(sdkInt, failed)
        return when (kind) {
            is LiveSurfaceKind.FRONT_BUFFERED ->
                frontBufferSurfaceFactory?.invoke(context)
                    ?: LegacyLiveSurface(liveView, transformProvider)
            is LiveSurfaceKind.LEGACY ->
                LegacyLiveSurface(liveView, transformProvider)
        }
    }

    /** Starts a new live stroke on the surface and prediction. */
    fun beginStroke(pointX: Float, pointY: Float, widthByte: Int) {
        surface.begin(pointX, pointY, widthByte)
        prediction.beginStroke()
        active = true
        livePointCount = 1
        startFrameLoop()
    }

    /** Feeds newly captured points to the surface. Each FloatArray is (pageX, pageY, widthByte). */
    fun appendPoints(points: List<FloatArray>) {
        surface.append(points)
        livePointCount += points.size
    }

    /** Records a point for prediction (page-space x, y + event timestamp ms). */
    fun recordPoint(eventTimeMs: Long, x: Float, y: Float) {
        prediction.recordPoint(eventTimeMs, x, y)
    }

    /** Commits the live stroke: hands it to the surface and ends prediction. */
    fun commitStroke() {
        surface.commit()
        prediction.endStroke()
        active = false
        livePointCount = 0
        stopFrameLoop()
    }

    /** Cancels the partial live stroke. */
    fun cancelStroke() {
        surface.cancel()
        prediction.endStroke()
        active = false
        livePointCount = 0
        stopFrameLoop()
    }

    /** Releases surface resources (detach / surface loss). */
    fun release() {
        stopFrameLoop()
        prediction.endStroke()
        surface.release()
    }

    /**
     * Replays all captured points (from index 0 to [pointCount]) onto a newly created
     * legacy surface after a front-buffer failure. Call this after [switchToLegacy].
     */
    fun replayTo(surface: LiveStrokeSurface, pointCount: Int) {
        if (pointCount <= 0) return
        // Re-read the first point to re-begin, then append the rest.
        val first = renderer.capturedPointsInRange(0, 1)
        if (first.isNotEmpty()) {
            surface.begin(first[0].x, first[0].y, first[0].widthByte)
        }
        if (pointCount > 1) {
            val rest = renderer.capturedPointsInRange(1, pointCount)
                .map { floatArrayOf(it.x, it.y, it.widthByte.toFloat()) }
            surface.append(rest)
        }
    }

    /** Switches the surface to legacy after a failure; in-progress points are replayed so the stroke is not lost. */
    fun switchToLegacy(context: Context) {
        stopFrameLoop()
        // Release the old prediction engine (drops any held MotionEventPredictor state).
        prediction.endStroke()
        surface.release()
        frontBufferFailed = true
        surface = createSurface(sdkInt, true, context)
        prediction = PredictionController(
            MotionEventPredictionEngine(liveView, transformProvider),
            surface
        )
        // Replay the in-progress stroke onto the new surface so nothing is lost.
        replayTo(surface, livePointCount)
        active = true
        startFrameLoop()
        surface.onFailure = null // legacy surface won't fail again
    }

    private fun startFrameLoop() {
        if (frameCallback != null) return
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (active) {
                    prediction.predictOncePerFrame()
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
        frameCallback = cb
        Choreographer.getInstance().postFrameCallback(cb)
    }

    private fun stopFrameLoop() {
        frameCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        frameCallback = null
    }
}
