package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [TwoFingerGesture] (pure focal-point and span math). */
public class TwoFingerGestureTest {

    private val g = TwoFingerGesture()

    @Test
    public fun purePanNoScale() {
        // Both pointers shift right by 50 px: focal shifts by 50, span unchanged.
        val a = g.focalSpan(100f, 100f, 200f, 100f)
        val b = g.focalSpan(150f, 100f, 250f, 100f)
        assertEquals(a.focalX + 50f, b.focalX, 0.001f)
        assertEquals(a.focalY, b.focalY, 0.001f)
        assertEquals(a.span, b.span, 0.001f)
    }

    @Test
    public fun pureZoom() {
        // Pointers move apart symmetrically around a fixed center: focal
        // unchanged, span grows.
        val a = g.focalSpan(100f, 100f, 300f, 100f)
        val b = g.focalSpan(50f, 100f, 350f, 100f)
        assertEquals(a.focalX, b.focalX, 0.001f)
        assertEquals(a.focalY, b.focalY, 0.001f)
        assertEquals(200f, a.span, 0.001f)
        assertEquals(300f, b.span, 0.001f)
    }

    @Test
    public fun zoomAndPan() {
        // Pointers move apart and the pair shifts right: focal moves and span grows.
        val a = g.focalSpan(100f, 100f, 300f, 100f)
        val b = g.focalSpan(60f, 120f, 360f, 120f)
        // focal: a=(200,100), b=(210,120)  span: a=200, b=300
        assertEquals(a.focalX + 10f, b.focalX, 0.001f)
        assertEquals(a.focalY + 20f, b.focalY, 0.001f)
        assertEquals(200f, a.span, 0.001f)
        assertEquals(300f, b.span, 0.001f)
    }

    @Test
    public fun diagonalSpan() {
        // Span is the Euclidean distance between the two pointers.
        val fs = g.focalSpan(0f, 0f, 3f, 4f)
        assertEquals(1.5f, fs.focalX, 0.001f)
        assertEquals(2f, fs.focalY, 0.001f)
        assertEquals(5f, fs.span, 0.001f)
    }

    @Test
    public fun zoomAroundPreviousFocalThenPanKeepsPagePointUnderCurrentFocal() {
        // Drives the same sequence PageTouchController uses: zoomAround(previousFocal,
        // factor), then panBy(currentFocal - previousFocal), then clamp. The page
        // point under the previous focal must end up under the current focal on
        // screen. The starting transform is chosen so clamp is a no-op (scale and
        // pan already within limits), isolating the zoom+pan composition.
        val t = ViewTransform()
        t.scale = 6f
        t.tx = -200f
        t.ty = 40f

        val prevFocalX = 300f
        val prevFocalY = 300f
        val currFocalX = 400f
        val currFocalY = 400f
        val factor = 1.5f

        // Page point that was under the previous focal.
        val pagePoint = t.screenToPage(prevFocalX, prevFocalY)

        t.zoomAround(prevFocalX, prevFocalY, factor)
        t.panBy(currFocalX - prevFocalX, currFocalY - prevFocalY)
        t.clamp(2000f, 4000f, 48f)

        val screenAfter = t.pageToScreen(pagePoint.x, pagePoint.y)
        assertEquals(currFocalX, screenAfter.x, 1f)
        assertEquals(currFocalY, screenAfter.y, 1f)
    }
}
