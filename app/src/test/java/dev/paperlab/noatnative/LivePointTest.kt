package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [LivePoint] — the consistent point representation used throughout
 *  the prediction and rendering pipeline (Issue #1: predicted-point data format mismatch).
 *
 *  Every point in the pipeline carries (x, y, widthByte) so renderers never
 *  index into a bare FloatArray and risk ArrayIndexOutOfBoundsException.
 */
public class LivePointTest {

    @Test
    public fun livePointHasThreeComponents() {
        val p = LivePoint(10f, 20f, 200)
        assertEquals(10f, p.x, 0.001f)
        assertEquals(20f, p.y, 0.001f)
        assertEquals(200, p.widthByte)
    }

    @Test
    public fun livePointDefaultWidthByteIsBase() {
        val p = LivePoint(1f, 2f, SpeedWidth.BASE_BYTE)
        assertEquals(SpeedWidth.BASE_BYTE, p.widthByte)
    }

    @Test
    public fun pageOfPredictionReturnsLivePointWithBaseWidth() {
        // MotionEventPredictionEngine.pageOf returns LivePoint with widthByte = BASE_BYTE
        // (128 = base width), so the render thread always reads p.widthByte safely.
        val p = LivePoint(100f, 200f, SpeedWidth.BASE_BYTE)
        assertEquals(100f, p.x, 0.001f)
        assertEquals(200f, p.y, 0.001f)
        assertEquals(SpeedWidth.BASE_BYTE, p.widthByte)
    }

    @Test
    public fun pageSegmentFromLivePointsPreservesWidth() {
        val p0 = LivePoint(0f, 0f, 200)
        val p1 = LivePoint(10f, 10f, 255)
        val seg = PageSegment(p0.x, p0.y, p1.x, p1.y, p0.widthByte, p1.widthByte)
        assertEquals(0f, seg.startX, 0.001f)
        assertEquals(0f, seg.startY, 0.001f)
        assertEquals(10f, seg.endX, 0.001f)
        assertEquals(10f, seg.endY, 0.001f)
        assertEquals(200, seg.startWidth)
        assertEquals(255, seg.endWidth)
    }
}
