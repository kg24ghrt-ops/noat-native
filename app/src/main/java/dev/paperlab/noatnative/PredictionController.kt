package dev.paperlab.noatnative

import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor

/**
 * Orchestrates motion prediction for the live stroke.
 *
 * Feeds every captured point (page-space x, y + event timestamp) to the
 * predictor, calls predict() once per frame, and hands the predicted tail to
 * the live surface via [LiveStrokeSurface.setPredicted]. Predicted points are
 * never stored in the stroke — they exist only for the current frame's front
 * buffer draw.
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
    private val transformProvider: TransformProvider
) {
    private var active = false

    companion object {
        /** Kill switch for prediction. When false, prediction is entirely off. */
        const val ENABLE_PREDICTION: Boolean = true
    }

    /** Starts prediction for a new stroke (fresh predictor state). */
    fun beginStroke() {
        active = true
        engine.release() // fresh state per stroke
    }

    /** Records one captured point (page-space x, y + event timestamp ms). */
    fun recordPoint(eventTimeMs: Long, x: Float, y: Float) {
        if (!ENABLE_PREDICTION || !active) return
        engine.record(eventTimeMs, x, y)
    }

    /** Call once per frame: predict the tail and hand it to the surface. */
    fun predictOncePerFrame() {
        if (!ENABLE_PREDICTION || !active) return
        val tail = engine.predict()
        surface.setPredicted(tail)
    }

    /** Ends prediction for the current stroke and releases the predictor. */
    fun endStroke() {
        active = false
        engine.release()
    }
}

/** Engine that predicts future stroke points. Injectable for unit testing. */
interface PredictionEngine {
    /** Records a captured point (page-space x, y + event timestamp in ms). */
    fun record(eventTimeMs: Long, x: Float, y: Float)

    /** Returns predicted future points (page-space [x, y] FloatArrays). */
    fun predict(): List<FloatArray>

    fun release()
}

/**
 * Production [PredictionEngine] backed by androidx.input MotionEventPredictor.
 * Converts page-space points to screen-space MotionEvents for the predictor,
 * and converts predicted screen-space points back to page space.
 *
 * [view] is passed to [MotionEventPredictor.newInstance] which needs a View
 * for display metrics.
 */
class MotionEventPredictionEngine(
    private val view: View,
    private val transformProvider: TransformProvider
) : PredictionEngine {
    private var predictor: MotionEventPredictor? = null
    private var lastEventTimeMs: Long = 0

    override fun record(eventTimeMs: Long, x: Float, y: Float) {
        lastEventTimeMs = eventTimeMs
        val screen = screenOf(x, y)
        val event = MotionEvent.obtain(
            eventTimeMs, eventTimeMs, MotionEvent.ACTION_MOVE,
            screen.first, screen.second, 0f, 0f, 0, 0f, 0f, 0, 0
        )
        predictor ?: MotionEventPredictor.newInstance(view).also { predictor = it }
        predictor!!.record(event)
        event.recycle()
    }

    override fun predict(): List<FloatArray> {
        val predictor = predictor ?: return emptyList()
        val predicted = predictor.predict()
        if (predicted == null) return emptyList()
        val pts = mutableListOf<FloatArray>()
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
    }

    private fun screenOf(pageX: Float, pageY: Float): Pair<Float, Float> {
        val t = transformProvider
        return Pair(pageX * t.scale + t.tx, pageY * t.scale + t.ty)
    }

    private fun pageOf(screenX: Float, screenY: Float): FloatArray {
        val t = transformProvider
        return floatArrayOf((screenX - t.tx) / t.scale, (screenY - t.ty) / t.scale)
    }
}
