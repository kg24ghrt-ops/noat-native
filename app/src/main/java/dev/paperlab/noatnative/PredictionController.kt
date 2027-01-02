package dev.paperlab.noatnative

import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor

/**
 * Orchestrates motion prediction for the live stroke.
 *
 * Feeds every captured point (page-space x, y + event timestamp + action) to the
 * predictor, calls predict() once per frame, and hands the predicted tail to
 * the active rendering surface via [LiveStrokeSurface.setPredicted]. Predicted points are
 * never stored in the stroke — they exist only for the current frame's front
 * buffer draw.
 *
 * The surface is provided at construction and can be rebound via [bindSurface] when the
 * active rendering surface is created lazily or replaced after a fallback.
 *
 * The complete MotionEvent lifecycle is recorded: ACTION_DOWN on stroke start,
 * ACTION_MOVE for movement, ACTION_UP on release, and ACTION_CANCEL on
 * cancellation. The original event timing and gesture lifecycle are preserved
 * (downTime is the time of the original ACTION_DOWN, not synthesized).
 *
 * [ENABLE_PREDICTION] is the kill switch: when false, the predictor is never
 * created and [setPredicted] is never called.
 *
 * [PredictionEngine] is injectable so the class is unit-testable on a plain JVM
 * without creating real [MotionEvent] instances.
 */
class PredictionController(
    private val engine: PredictionEngine,
    private val surface: LiveStrokeSurface,
    /** Injectable kill switch; defaults to the release-time constant [ENABLE_PREDICTION]. */
    private val enabled: Boolean = ENABLE_PREDICTION
) {
    private var active = false
    /** The active rendering surface predictions are drawn to. Rebindable after surface replacement. */
    private var drawSurface: LiveStrokeSurface = surface

    companion object {
        /**
         * Kill switch for prediction. When false, prediction is entirely off:
         * no predictor work, and the predicted tail is never drawn.
         *
         * OFF for 1.14.1 (measured report on Xiaomi Civi 3, Android 15): the
         * predicted tail is drawn ahead of the finger from the last captured point plus
         * predictor output; on curves and direction changes it swings wide of the
         * true trajectory and reads as a second, temporary (vanishes on lift) ghost
         * line alongside the stroke. The predictor is kept behind this constant so
         * prediction can be re-enabled after on-device validation.
         */
        const val ENABLE_PREDICTION: Boolean = false
    }

    /** Starts prediction for a new stroke (fresh predictor state). */
    fun beginStroke() {
        active = true
        engine.release() // fresh state per stroke
    }

    /**
     * Records one captured point (page-space x, y + event timestamp ms + action).
     * The action is one of MotionEvent.ACTION_DOWN / ACTION_MOVE / ACTION_UP /
     * ACTION_CANCEL and is forwarded to the underlying predictor so it sees the
     * complete gesture lifecycle.
     */
    fun recordPoint(eventTimeMs: Long, x: Float, y: Float, action: Int = MotionEvent.ACTION_MOVE) {
        if (!enabled || !active) return
        engine.record(eventTimeMs, x, y, action)
    }

    /** Call once per frame: predict the tail and hand it to the active rendering surface. */
    fun predictOncePerFrame() {
        if (!enabled || !active) return
        // Prediction drawing is front-buffer only: LegacyLiveSurface.setPredicted is a
        // no-op, so skip the (potentially native-backed) predictor work entirely after
        // a fallback to legacy. Avoids wasted predictor cycles every frame.
        if (drawSurface is LegacyLiveSurface) return
        val tail = engine.predict()
        drawSurface.setPredicted(tail)
    }

    /** Rebinds the rendering surface predictions are drawn to. Call after the active
     *  surface is created or replaced (e.g. lazily on first stroke, or after a fallback
     *  to legacy). Keeps one controller instance and avoids stale surface references. */
    fun bindSurface(surface: LiveStrokeSurface) {
        drawSurface = surface
    }

    /** Ends prediction for the current stroke and releases the predictor. */
    fun endStroke() {
        active = false
        engine.release()
    }
}

/** Engine that predicts future stroke points. Injectable for unit testing. */
interface PredictionEngine {
    /**
     * Records a captured point (page-space x, y + event timestamp in ms + action).
     * [action] is one of MotionEvent.ACTION_DOWN / ACTION_MOVE / ACTION_UP /
     * ACTION_CANCEL.
     */
    fun record(eventTimeMs: Long, x: Float, y: Float, action: Int)

    /** Returns predicted future points (page-space [LivePoint] instances). */
    fun predict(): List<LivePoint>

    fun release()
}

/**
 * Production [PredictionEngine] backed by androidx.input MotionEventPredictor.
 * Converts page-space points to screen-space MotionEvents for the predictor,
 * and converts predicted screen-space points back to page space.
 *
 * The complete MotionEvent lifecycle is recorded: ACTION_DOWN, ACTION_MOVE,
 * ACTION_UP, and ACTION_CANCEL. The original downTime (time of the first
 * ACTION_DOWN) is preserved for all events in the gesture.
 *
 * [view] is passed to [MotionEventPredictor.newInstance] which needs a View
 * for display metrics.
 */
class MotionEventPredictionEngine(
    private val view: View,
    private val transformProvider: TransformProvider
) : PredictionEngine {
    private var predictor: MotionEventPredictor? = null
    /** Time of the most recent ACTION_DOWN event; used as downTime for all events in the gesture. */
    private var downTimeMs: Long = 0
    private var lastEventTimeMs: Long = 0

    override fun record(eventTimeMs: Long, x: Float, y: Float, action: Int) {
        lastEventTimeMs = eventTimeMs
        if (action == MotionEvent.ACTION_DOWN) {
            downTimeMs = eventTimeMs
        }
        val screen = screenOf(x, y)
        val event = MotionEvent.obtain(
            downTimeMs, eventTimeMs, action,
            screen.first, screen.second, 0f, 0f, 0, 0f, 0f, 0, 0
        )
        predictor ?: MotionEventPredictor.newInstance(view).also { predictor = it }
        predictor!!.record(event)
        event.recycle()
    }

    override fun predict(): List<LivePoint> {
        val predictor = predictor ?: return emptyList()
        val predicted = predictor.predict()
        if (predicted == null) return emptyList()
        val pts = mutableListOf<LivePoint>()
        val size = predicted.historySize
        for (i in 0 until size) {
            pts.add(pageOf(predicted.getHistoricalX(i), predicted.getHistoricalY(i)))
        }
        pts.add(pageOf(predicted.x, predicted.y))
        return pts
    }

    override fun release() {
        // MotionEventPredictor has no release(); nothing to do.
        predictor = null
        downTimeMs = 0
        lastEventTimeMs = 0
    }

    private fun screenOf(pageX: Float, pageY: Float): Pair<Float, Float> {
        val t = transformProvider
        return Pair(pageX * t.scale + t.tx, pageY * t.scale + t.ty)
    }

    /** Converts a screen-space point back to page space with the base width byte. */
    private fun pageOf(screenX: Float, screenY: Float): LivePoint {
        val t = transformProvider
        return LivePoint(
            (screenX - t.tx) / t.scale,
            (screenY - t.ty) / t.scale,
            SpeedWidth.BASE_BYTE // predicted points use base width
        )
    }
}
