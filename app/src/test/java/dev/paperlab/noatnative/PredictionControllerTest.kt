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
        var predictCalls = 0
        var released = false
        val returnTail: MutableList<FloatArray> = mutableListOf()

        override fun record(eventTimeMs: Long, x: Float, y: Float) {
            recordedPoints.add(Triple(eventTimeMs, x, y))
        }

        override fun predict(): List<FloatArray> {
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
        var began = false
        var appended = 0
        var committed = false
        var cancelled = false
        var released = false
        var lastPredicted: List<FloatArray>? = null

        override fun begin(pointX: Float, pointY: Float, widthByte: Int) { began = true }
        override fun append(fromIndex: Int, toIndex: Int) { appended++ }
        override fun setPredicted(predictedPoints: List<FloatArray>?) { lastPredicted = predictedPoints }
        override fun commit() { committed = true }
        override fun cancel() { cancelled = true }
        override fun release() { released = true }
    }

    private fun newTuple(scale: Float, tx: Float, ty: Float) = object : TransformProvider {
        override val scale: Float = scale
        override val tx: Float = tx
        override val ty: Float = ty
    }

    @Test
    public fun predictOncePerFrameHandsTailToSurface() {
        val engine = FakeEngine()
        engine.returnTail.add(floatArrayOf(100f, 200f))
        engine.returnTail.add(floatArrayOf(110f, 210f))
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        controller.beginStroke()
        controller.predictOncePerFrame()
        controller.endStroke()
        assertEquals(1, engine.predictCalls)
        assertEquals(2, surface.lastPredicted!!.size)
        assertEquals(100f, surface.lastPredicted!![0][0], 0.001f)
        assertEquals(200f, surface.lastPredicted!![0][1], 0.001f)
        assertTrue(engine.released)
    }

    @Test
    public fun predictWhenInactiveDoesNothing() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        controller.predictOncePerFrame() // not active
        assertEquals(0, engine.predictCalls)
        assertNull(surface.lastPredicted)
        assertFalse(engine.released)
    }

    @Test
    public fun endStrokeReleasesEngine() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        controller.beginStroke()
        controller.endStroke()
        assertTrue(engine.released)
    }

    @Test
    public fun enabledFlagIsTrue() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        assertTrue(PredictionController.ENABLE_PREDICTION)
    }

    @Test
    public fun surfaceLifecycleCallsAreForwarded() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        controller.beginStroke()
        assertTrue(engine.released) // fresh predictor state per stroke
        controller.recordPoint(1000, 10f, 20f)
        assertEquals(1, engine.recordedPoints.size)
        controller.predictOncePerFrame()
        assertEquals(1, engine.predictCalls)
        assertNotNull(surface.lastPredicted)
        controller.endStroke()
        assertTrue(engine.released)
    }

    @Test
    public fun predictWhenInactiveDoesNotRelease() {
        val engine = FakeEngine()
        val surface = FakeSurface()
        val controller = PredictionController(engine, surface, newTuple(2f, 10f, 20f))
        controller.predictOncePerFrame() // not active
        assertEquals(0, engine.predictCalls)
        assertFalse(engine.released)
    }
}
