package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [ViewTransform] (page <-> screen mapping, pure Kotlin). */
public class ViewTransformTest {

    @Test
    public fun fitWidthScalesSheetToViewWidth() {
        val t = ViewTransform()
        val minScale = t.fitWidth(1080f, 1920f, 48f)
        assertEquals(1080f / PAGE_WIDTH, minScale, 0.001f)
        assertEquals(minScale, t.scale, 0.001f)
        assertEquals(0f, t.tx, 0.001f)
        // Sheet top should be below the toolbar bottom.
        assertTrue(t.ty >= 48f)
    }

    @Test
    public fun screenToPageAndBackRoundTrips() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        val pageX = 100f
        val pageY = 200f
        val screen = t.pageToScreen(pageX, pageY)
        val back = t.screenToPage(screen.x, screen.y)
        assertEquals(pageX, back.x, 0.001f)
        assertEquals(pageY, back.y, 0.001f)
    }

    @Test
    public fun zoomAroundKeepsFocusPointFixed() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        val focusX = 540f
        val focusY = 1000f
        val pageFocus = t.screenToPage(focusX, focusY)
        t.zoomAround(focusX, focusY, 2f)
        val screenAfter = t.pageToScreen(pageFocus.x, pageFocus.y)
        assertEquals(focusX, screenAfter.x, 1f)
        assertEquals(focusY, screenAfter.y, 1f)
    }

    @Test
    public fun clampRespectsMinAndMaxScale() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        val minScale = t.scale
        val maxScale = 5f * minScale
        t.scale = 100f // absurdly high
        t.clamp(1080f, 1920f, 48f)
        assertTrue(t.scale <= maxScale + 0.001f)
        assertTrue(t.scale >= minScale - 0.001f)
    }

    @Test
    public fun clampsPanWhenSheetWiderThanViewport() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        t.scale = 3f * t.scale // zoom in so sheet is wider
        t.clamp(1080f, 1920f, 48f)
        val sheetW = PAGE_WIDTH * t.scale
        // tx must keep the sheet within [availW - sheetW, 0]
        val minTx = 1080f - sheetW
        assertTrue(t.tx >= minTx - 0.001f)
        assertTrue(t.tx <= 0.001f)
    }

    @Test
    public fun centersSheetWhenSmallerThanViewport() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        t.clamp(2000f, 3000f, 48f)
        val sheetW = PAGE_WIDTH * t.scale
        val sheetH = PAGE_HEIGHT * t.scale
        // clamp re-scales to minScale = viewW / PAGE_WIDTH, then centers.
        val minScale = 2000f / PAGE_WIDTH
        assertEquals(minScale, t.scale, 0.001f)
        assertEquals((2000f - sheetW) / 2f, t.tx, 0.001f)
        val availH = 3000f - 48f
        assertEquals(48f + (availH - sheetH) / 2f, t.ty, 0.001f)
    }

    @Test
    public fun clampsPanBothAxesWhenSheetLargerThanViewport() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        t.scale = 4f * t.scale // zoom in so sheet exceeds the viewport
        t.clamp(1080f, 1920f, 48f)
        val sheetW = PAGE_WIDTH * t.scale
        val sheetH = PAGE_HEIGHT * t.scale
        // tx must keep the sheet within [availW - sheetW, 0]
        val minTx = 1080f - sheetW
        assertTrue(t.tx >= minTx - 0.001f)
        assertTrue(t.tx <= 0.001f)
        // ty must keep the sheet within [contentTop + availH - sheetH, contentTop]
        val availH = 1920f - 48f
        val minTy = 48f + availH - sheetH
        assertTrue(t.ty >= minTy - 0.001f)
        assertTrue(t.ty <= 48f + 0.001f)
    }

    @Test
    public fun minScaleIsFitWidthScale() {
        val t = ViewTransform()
        val minScale = t.fitWidth(1080f, 1920f, 48f)
        t.scale = 0f // below min
        t.clamp(1080f, 1920f, 48f)
        assertEquals(minScale, t.scale, 0.001f)
    }

    @Test
    public fun maxScaleIsFiveTimesFitWidthScale() {
        val t = ViewTransform()
        t.fitWidth(1080f, 1920f, 48f)
        val maxScale = 5f * t.scale
        t.scale = 1000f // above max
        t.clamp(1080f, 1920f, 48f)
        assertEquals(maxScale, t.scale, 0.001f)
    }
}
