package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [PredictionController] (pure JVM, fake prediction engine). */
public class PredictionControllerTest {

    /** Fake engine that records calls and returns canned predictions. */
    private class FakeEngine : PredictionEngine {
        var recordedPoints = mutableListOf<Triple<Long, Float, Float>>()
        var recordedActions = mutableListOf<Int>()
        var predictCalls = 0
        var released = false
        val returnTail: MutableList<LivePoint> = mutableListOf()

        override fun record(eventTimeMs: Long, x: Float, y: Float, action: Int) {
            recordedPoints.add(Triple(eventTimeMs, x, y))
            recordedActions.add(action)
        }

        override fun predict(): List<LivePoint> {
            predictCalls++
            return returnTail
        }

        override fun release() {
            released = true
        }
    }

    private class FakeSurface : LiveStrokeSurface {
        override var onFailure: ((Throwable) -> Unit)? = null
        override val transformProvider: TransformProvider = object : TransformProvider {
            override val scale: Float = 2f
            override val tx: Float = 10f
            override val ty: Float = 20f
        }
        var lastPredicted: List<LivePoint>? = null
        var lastAppended: List<LivePoint>? = null

        override fun begin(pointX: Float, pointY: Float, widthByte: Int) {}
        override fun append(points: List<LivePoint>) { lastAppended = points }
        override fun setPredicted(predictedPoints: List<LivePoint>?) { lastPredicted = predictedPoints }
        override fun commit() {}
        override fun cancel() {}
        override fun release() {}
    }

    private fun newTuple(scale: Float, tx: Float, ty: Float) = object : TransformProvider {
        override val scale: Float = scale
        override val tx: Float = tx
        override val ty: Float = ty
    }

    @Test
    public fun predictOncePerFrameHandsTailToSurface() {
        val engine = FakeEngine()
        engine.returnTail.add(LivePoint(100f, 200f, SpeedWidth.BASE_BYTE))
        engine.returnTail.add(LivePoint(110f, 210f, SpeedWidth.BASE_BYTE))
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, true)
        controller.beginStroke()
        controller.predictOncePerFrame()
        controller.endStroke()
        assertEquals(1, engine.predictCalls)
        assertEquals(2, surface.lastPredicted!!.size)
        assertEquals(100f, surface.lastPredicted!![0].x, 0.001f)
        assertEquals(200f, surface.lastPredicted!![0].y, 0.001f)
        assertTrue(engine.released)
    }

    @Test
    public fun predictWhenInactiveDoesNothing() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface)
        controller.predictOncePerFrame() // not active
        assertEquals(0, engine.predictCalls)
        assertNull(surface.lastPredicted)
        assertFalse(engine.released)
    }

    @Test
    public fun endStrokeReleasesEngine() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface)
        controller.beginStroke()
        controller.endStroke()
        assertTrue(engine.released)
    }

    @Test
    public fun enabledFlagIsFalseForRelease() {
        // 1.14.1 (measured report on Xiaomi Civi 3, Android 15): the predicted
        // tail rendered as a temporary ghost line alongside the stroke. The kill
        // switch is off until prediction is re-validated on device.
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface)
        assertFalse(PredictionController.ENABLE_PREDICTION)
    }

    @Test
    public fun surfaceLifecycleCallsAreForwarded() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, true)
        controller.beginStroke()
        assertTrue(engine.released) // fresh predictor state per stroke
        controller.recordPoint(1000, 10f, 20f, android.view.MotionEvent.ACTION_DOWN)
        assertEquals(1, engine.recordedPoints.size)
        assertEquals(android.view.MotionEvent.ACTION_DOWN, engine.recordedActions[0])
        controller.predictOncePerFrame()
        assertEquals(1, engine.predictCalls)
        assertNotNull(surface.lastPredicted)
        controller.endStroke()
        assertTrue(engine.released)
    }

    @Test
    public fun recordPointRecordsCompleteLifecycle() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, true)
        controller.beginStroke()
        controller.recordPoint(1000, 10f, 20f, android.view.MotionEvent.ACTION_DOWN)
        controller.recordPoint(1010, 11f, 21f, android.view.MotionEvent.ACTION_MOVE)
        controller.recordPoint(1020, 12f, 22f, android.view.MotionEvent.ACTION_UP)
        assertEquals(3, engine.recordedPoints.size)
        assertEquals(android.view.MotionEvent.ACTION_DOWN, engine.recordedActions[0])
        assertEquals(android.view.MotionEvent.ACTION_MOVE, engine.recordedActions[1])
        controller.endStroke()
    }

    @Test
    public fun surfaceBoundAfterConstructionReceivesPredictedTail() {
        // Finding 1 regression: PredictionController is constructed with a temporary
        // surface in LiveStrokeController.init, then rebound to the real lazily-created
        // surface in beginStroke via bindSurface. After rebinding, predictOncePerFrame
        // must hand the predicted tail to the actual surface, not the discarded temp.
        val engine = FakeEngine()
        engine.returnTail.add(LivePoint(100f, 200f, SpeedWidth.BASE_BYTE))
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, true)
        controller.beginStroke()
        controller.bindSurface(surface) // simulate LiveStrokeController.beginStroke
        controller.predictOncePerFrame()
        assertEquals(1, engine.predictCalls)
        assertNotNull(surface.lastPredicted)
        assertEquals(1, surface.lastPredicted!!.size)
        assertEquals(100f, surface.lastPredicted!![0].x, 0.001f)
        assertEquals(200f, surface.lastPredicted!![0].y, 0.001f)
        controller.endStroke()
    }

    @Test
    public fun disabledPredictorRecordsNothingAndPredictsNothing() {
        // Release state for 1.14.1 (Xiaomi Civi 3 measured report): the kill
        // switch off means the predictor is never driven and no tail is drawn.
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, false)
        controller.beginStroke()
        controller.recordPoint(1000, 10f, 20f, android.view.MotionEvent.ACTION_DOWN)
        controller.predictOncePerFrame()
        controller.endStroke()
        assertEquals(0, engine.recordedPoints.size)
        assertEquals(0, engine.predictCalls)
        assertNull(surface.lastPredicted)
    }

    @Test
    public fun releaseDefaultIsDisabled() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface)
        controller.beginStroke()
        controller.recordPoint(1000, 10f, 20f, android.view.MotionEvent.ACTION_DOWN)
        controller.predictOncePerFrame()
        controller.endStroke()
        assertEquals(0, engine.recordedPoints.size)
        assertEquals(0, engine.predictCalls)
        assertNull(surface.lastPredicted)
    }
}
