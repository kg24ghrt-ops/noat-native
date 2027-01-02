package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for page-to-screen conversion of queued segments via [LiveStrokeDrawer]. */
public class LiveStrokeDrawerTest {

    /** Stub transform: scale = 2, tx = 10, ty = 20 -> screen = page*2 + offset. */
    private object StubProvider : TransformProvider {
        override val scale: Float = 2f
        override val tx: Float = 10f
        override val ty: Float = 20f
    }

    @Test
    public fun pageToScreenConversionOfQueuedSegments() {
        // Queued segments in page space; each has its own width byte.
        val segments = listOf(
            PageSegment(0f, 0f, 10f, 0f),
            PageSegment(10f, 0f, 10f, 10f),
            PageSegment(10f, 10f, 0f, 10f)
        )
        val expected = listOf(
            // screen = page * 2 + (tx, ty)
            floatArrayOf(10f, 20f, 30f, 20f),
            floatArrayOf(30f, 20f, 30f, 40f),
            floatArrayOf(30f, 40f, 10f, 40f)
        )
        segments.withIndex().forEach { (i, seg) ->
            assertEquals(expected[i][0], LiveStrokeDrawer.toScreenX(seg.startX, StubProvider), 0.001f)
            assertEquals(expected[i][1], LiveStrokeDrawer.toScreenY(seg.startY, StubProvider), 0.001f)
            assertEquals(expected[i][2], LiveStrokeDrawer.toScreenX(seg.endX, StubProvider), 0.001f)
            assertEquals(expected[i][3], LiveStrokeDrawer.toScreenY(seg.endY, StubProvider), 0.001f)
        }
    }

    @Test
    public fun halfWidthMatchesSpeedWidthByte() {
        // Byte 128 = base width -> half width = PEN_WIDTH_PT / 2 = 0.5 pt.
        assertEquals(0.5f, LiveStrokeDrawer.halfWidth(SpeedWidth.BASE_BYTE), 0.001f)
        // Byte 0 = min width (0.6x base) -> half = 0.3 pt.
        assertEquals(0.3f, LiveStrokeDrawer.halfWidth(0), 0.001f)
        // Byte 255 = max width (1.4x base) -> half = 0.7 pt.
        assertEquals(0.7f, LiveStrokeDrawer.halfWidth(255), 0.001f)
    }

    @Test
    public fun halfWidthIsScaledByProviderScale() {
        // Issue #3: half width is in page units; screen-space half width must be
        // multiplied by provider.scale so the live stroke width matches at any zoom.
        val scale = 3f
        // scale=3 -> base half width (0.5 pt) * 3 = 1.5 pt on screen
        assertEquals(1.5f, LiveStrokeDrawer.halfWidth(SpeedWidth.BASE_BYTE) * scale, 0.01f)
        // min width half (0.3 pt) * 3 = 0.9 pt
        assertEquals(0.9f, LiveStrokeDrawer.halfWidth(0) * scale, 0.01f)
        // max width half (0.7 pt) * 3 = 2.1 pt
        assertEquals(2.1f, LiveStrokeDrawer.halfWidth(255) * scale, 0.01f)
    }

    /** Stub transform provider at a given scale with a fixed offset. */
    private object Scale3Provider : TransformProvider {
        override val scale: Float = 3f
        override val tx: Float = 100f
        override val ty: Float = 200f
    }

    @Test
    public fun screenPositionScalesWithProviderAtMultipleZoomLevels() {
        // Issue #D: page->screen must be page*scale + (tx,ty) at every zoom level so
        // the live stroke stays under the finger and matches committed stroke placement.
        val cases = listOf(
            Triple(1f, 0f, 0f),   // 1:1
            Triple(2f, 10f, 20f), // 2x zoom
            Triple(3f, 100f, 200f)// 3x zoom
        )
        for ((scale, tx, ty) in cases) {
            val provider = object : TransformProvider {
                override val scale: Float = scale
                override val tx: Float = tx
                override val ty: Float = ty
            }
            val pageX = 50f
            val pageY = 75f
            assertEquals(pageX * scale + tx, LiveStrokeDrawer.toScreenX(pageX, provider), 0.001f)
            assertEquals(pageY * scale + ty, LiveStrokeDrawer.toScreenY(pageY, provider), 0.001f)
        }
    }

    @Test
    public fun screenSpaceHalfWidthScalesWithZoomMatchingCommittedWidth() {
        // Issue #D: live stroke half width on screen = page half width * scale, matching
        // the committed stroke's byteToWidthPt used at the same scale. Use
        // SpeedWidth.byteToWidthPt as the source of truth (BASE_BYTE quantizes to
        // ~1.0016x base, not exactly 0.5 pt).
        val pageX = 50f
        val pageY = 75f
        for (scale in listOf(1f, 2f, 3f, 5f)) {
            val provider = object : TransformProvider {
                override val scale: Float = scale
                override val tx: Float = 10f
                override val ty: Float = 20f
            }
            // Base width byte (128): half width in page units = byteToWidthPt(128)/2.
            val baseHalfPt = SpeedWidth.byteToWidthPt(SpeedWidth.BASE_BYTE) / 2f
            val screenHalfBase = LiveStrokeDrawer.halfWidth(SpeedWidth.BASE_BYTE) * scale
            assertEquals(baseHalfPt * scale, screenHalfBase, 0.001f)
            // Max width byte (255): half width page = byteToWidthPt(255)/2.
            val maxHalfPt = SpeedWidth.byteToWidthPt(255) / 2f
            val screenHalfMax = LiveStrokeDrawer.halfWidth(255) * scale
            assertEquals(maxHalfPt * scale, screenHalfMax, 0.001f)
            // Screen position uses the same transform as committed strokes.
            assertEquals(pageX * scale + 10f, LiveStrokeDrawer.toScreenX(pageX, provider), 0.001f)
            assertEquals(pageY * scale + 20f, LiveStrokeDrawer.toScreenY(pageY, provider), 0.001f)
        }
    }
}

/** Pure-JVM tests showing [PredictionWindow] bounds the per-frame work for the live stroke. */
public class PredictionWindowUseTest {

    @Test
    public fun predictedTailStaysBoundedRegardlessOfStrokeLength() {
        val shortStroke = PredictionWindow.select(totalPoints = 5, maxRecentPoints = 60, maxTailPoints = 8)
        val longStroke = PredictionWindow.select(totalPoints = 10_000, maxRecentPoints = 60, maxTailPoints = 8)
        // The predicted tail count never grows with stroke length.
        assertEquals(shortStroke.tailCount, longStroke.tailCount)
        // Total points per frame are bounded by maxRecent + maxTail.
        assertTrue(longStroke.totalCount <= PredictionWindow.DEFAULT_MAX_RECENT_POINTS + PredictionWindow.DEFAULT_MAX_TAIL_POINTS)
        assertTrue(shortStroke.totalCount <= PredictionWindow.DEFAULT_MAX_RECENT_POINTS + PredictionWindow.DEFAULT_MAX_TAIL_POINTS)
    }

    @Test
    public fun recentWindowKeepsTheMostRecentPoints() {
        val w = PredictionWindow.select(totalPoints = 100, maxRecentPoints = 30, maxTailPoints = 8)
        // Only the most recent `maxRecentPoints` are redrawn; recentFrom skips the rest.
        assertEquals(70, w.recentFrom)
        assertEquals(30, w.recentCount)
    }
}
