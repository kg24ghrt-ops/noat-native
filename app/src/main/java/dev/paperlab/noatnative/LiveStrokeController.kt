package dev.paperlab.noatnative

import android.content.Context
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View

/**
 * Owns the live-stroke surface and the prediction controller for one page view.
 *
 * Selects the surface via [LiveSurfaceSelector] (front-buffered LowLatencyCanvasView on API 29+,
 * legacy path-on-liveView otherwise). If the surface reports [LiveStrokeSurface.onFailure],
 * switches to the legacy surface for the rest of the process without losing the in-progress
 * stroke (callers re-append its points via [replayTo]).
 *
 * The surface is created lazily on [beginStroke] so that [frontBufferSurfaceFactory] can be
 * set after construction (Issue #9: front-buffer view attachment lifecycle). The factory is
 * consulted each time a surface is created, so replacing the factory before the first stroke
 * causes the front-buffered surface to be used.
 *
 * Also drives the per-frame prediction loop: [PredictionController.predictOncePerFrame] is
 * called on every Choreographer frame while a stroke is active.
 */
class LiveStrokeController(
    private val context: Context,
    private val renderer: CanvasStrokeRenderer,
    private val liveView: LiveStrokeView,
    private val transformProvider: TransformProvider,
    /** Optional factory for the front-buffered surface (wired at integration). Settable after construction. */
    var frontBufferSurfaceFactory: ((Context) -> LiveStrokeSurface)? = null
) {
    private val sdkInt = android.os.Build.VERSION.SDK_INT
    private var frontBufferFailed = false
    /** Kept live points handed to the surface this stroke, for replay on failure fallback. */
    private var liveKeptPointCount = 0
    /** The current live surface (created lazily on first [beginStroke]). */
    private var _surface: LiveStrokeSurface? = null
    /** The current live surface (may be replaced by legacy after a failure). */
    val surface: LiveStrokeSurface
        get() = _surface ?: createSurface(sdkInt, frontBufferFailed, context).also { _surface = it }

    /** The prediction controller (killed by ENABLE_PREDICTION). */
    var prediction: PredictionController

    private var frameCallback: Choreographer.FrameCallback? = null
    private var active = false

    init {
        // Create the prediction controller with a temporary surface; the real surface
        // is created lazily on [beginStroke] so the factory can be set first.
        val tmp = LegacyLiveSurface(liveView, transformProvider)
        prediction = PredictionController(
            MotionEventPredictionEngine(liveView, transformProvider),
            tmp
        )
        tmp.onFailure = { throwable -> switchToLegacy(context) }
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

    /**
     * Replaces the front-buffer surface factory and recreates the surface if it has not
     * been created yet. Used by the integration layer (e.g. PageView) to wire the
     * [FrontBufferedLiveSurface] and attach its view to the view hierarchy.
     */
    fun updateFrontBufferSurfaceFactory(factory: ((Context) -> LiveStrokeSurface)?) {
        frontBufferSurfaceFactory = factory
        // Discard the lazily-created surface so the next [beginStroke] uses the new factory.
        _surface = null
    }

    /** Starts a new live stroke on the surface and prediction. */
    fun beginStroke(pointX: Float, pointY: Float, widthByte: Int) {
        val s = surface
        s.begin(pointX, pointY, widthByte)
        // The front-buffered surface draws the live ink itself; the legacy
        // liveView must not draw a second copy on top of it. Hide liveView
        // while the front buffer renders, restore it on commit/cancel/release
        // and on fallback to the legacy surface.
        liveView.visibility = if (s is FrontBufferedLiveSurface) View.GONE else View.VISIBLE
        prediction.bindSurface(s) // predictions draw to the actual active surface
        prediction.beginStroke()
        active = true
        liveKeptPointCount = 1
        startFrameLoop()
    }

    /** Feeds newly kept points to the surface. Each LivePoint is (pageX, pageY, widthByte); kept points are the same stream used at commit. */
    fun appendPoints(points: List<LivePoint>) {
        surface.append(points)
        liveKeptPointCount += points.size
    }

    /** Records a point for prediction (page-space x, y + event timestamp ms + action). */
    fun recordPoint(eventTimeMs: Long, x: Float, y: Float, action: Int = MotionEvent.ACTION_MOVE) {
        prediction.recordPoint(eventTimeMs, x, y, action)
    }

    /** Commits the live stroke: hands it to the surface and ends prediction. */
    fun commitStroke() {
        surface.commit()
        prediction.endStroke()
        active = false
        liveKeptPointCount = 0
        liveView.visibility = View.VISIBLE
        stopFrameLoop()
    }

    /** Cancels the partial live stroke. */
    fun cancelStroke() {
        surface.cancel()
        prediction.endStroke()
        active = false
        liveKeptPointCount = 0
        liveView.visibility = View.VISIBLE
        stopFrameLoop()
    }

    /** Releases surface resources (detach / surface loss). */
    fun release() {
        stopFrameLoop()
        prediction.endStroke()
        _surface?.release()
        _surface = null
        liveView.visibility = View.VISIBLE
    }

    /**
     * Replays all kept points (from index 0 to [pointCount]) onto a newly created
     * legacy surface after a front-buffer failure. Call this after [switchToLegacy].
     */
    fun replayTo(surface: LiveStrokeSurface, pointCount: Int) {
        if (pointCount <= 0) return
        // Re-read the first point to re-begin, then append the rest.
        val first = renderer.keptPointsInRange(0, 1)
        if (first.isNotEmpty()) {
            surface.begin(first[0].x, first[0].y, first[0].widthByte)
        }
        if (pointCount > 1) {
            val rest = renderer.keptPointsInRange(1, pointCount)
            surface.append(rest)
        }
    }

    /** Switches the surface to legacy after a failure; in-progress points are replayed so the stroke is not lost. */
    fun switchToLegacy(context: Context) {
        stopFrameLoop()
        // Release the old prediction engine (drops any held MotionEventPredictor state).
        prediction.endStroke()
        _surface?.release()
        frontBufferFailed = true
        _surface = null // force recreation via [surface] getter
        val newSurface = createSurface(sdkInt, true, context)
        liveView.visibility = View.VISIBLE
        // The legacy view draws only what setLivePath holds; during the
        // front-buffer stroke it was hidden and left with a stale (empty)
        // path. Point it at the in-progress path and redraw, so the replay
        // below actually renders instead of invalidating an empty view.
        liveView.setLivePath(renderer.inProgressPath)
        liveView.invalidate()
        _surface = newSurface
        // The legacy surface won't fail again: detach the failure callback before
        // replaying, so replayTo's render calls cannot re-enter switchToLegacy.
        newSurface.onFailure = null
        prediction = PredictionController(
            MotionEventPredictionEngine(liveView, transformProvider),
            newSurface
        )
        // Replay the in-progress stroke onto the new surface so nothing is lost.
        replayTo(newSurface, liveKeptPointCount)
        active = true
        startFrameLoop()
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
