package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [CapturedInkTracker] — the production logic [FrontBufferedLiveSurface]
 * uses to restore captured ink after clearing the predicted-tail rectangle.
 * These drive the actual production class; they do not re-implement the algorithm.
 */
public class CapturedInkTrackerTest {

    private fun pt(x: Float, y: Float, w: Int = SpeedWidth.BASE_BYTE) = LivePoint(x, y, w)

    /** Base half width in page units: PEN_WIDTH_PT (1 pt) * 1.0 = 0.5 pt. */
    private val baseHalf = SpeedWidth.byteToHalfWidthPt(SpeedWidth.BASE_BYTE)

    @Test
    public fun boundsOfSinglePointInflatesByHalfWidth() {
        val b = CapturedInkTracker.boundsOf(listOf(pt(10f, 20f, 128)))!!
        assertEquals(10f - baseHalf, b.minX, 1e-5f)
        assertEquals(20f - baseHalf, b.minY, 1e-5f)
        assertEquals(10f + baseHalf, b.maxX, 1e-5f)
        assertEquals(20f + baseHalf, b.maxY, 1e-5f)
    }

    @Test
    public fun boundsOfBatchUsesMaxHalfWidth() {
        // First point narrow (0), second point wide (255): the batch bounds must use the wide one.
        val b = CapturedInkTracker.boundsOf(listOf(pt(0f, 0f, 0), pt(10f, 0f, 255)))!!
        val wideHalf = SpeedWidth.byteToHalfWidthPt(255)
        // Bounds inflate by the batch's maximum half width on every side.
        assertEquals(-wideHalf, b.minX, 1e-4f)
        assertEquals(10f + wideHalf, b.maxX, 1e-4f)
    }

    @Test
    public fun intersectsTouchingEdges() {
        val a = StrokeBounds(0f, 0f, 10f, 10f)
        val b = StrokeBounds(10f, 0f, 20f, 10f)
        assertTrue(CapturedInkTracker.intersects(a, b))
        assertEquals(false, CapturedInkTracker.intersects(a, StrokeBounds(10.1f, 0f, 20f, 10f)))
    }

    @Test
    public fun tailBoundsIncludeStartPointAndMargin() {
        val start = pt(0f, 0f)
        val tail = listOf(pt(3f, 0f), pt(6f, 0f))
        val b = CapturedInkTracker.tailScreenBounds(start, tail, scale = 2f, tx = 100f, ty = 50f, marginPx = 2f)!!
        // Left edge: start.x*2+100 = 100, half = baseHalf*2, margin 2
        assertEquals(100f - baseHalf * 2f - 2f, b.minX, 1e-4f)
        assertEquals(50f - baseHalf * 2f - 2f, b.minY, 1e-4f)
        assertEquals(100f + 12f + baseHalf * 2f + 2f, b.maxX, 1e-4f)
        assertEquals(50f + baseHalf * 2f + 2f, b.maxY, 1e-4f)
    }

    @Test
    public fun tailBoundsNullWhenNoStartAndNoTail() {
        assertNull(CapturedInkTracker.tailScreenBounds(null, emptyList(), 1f, 0f, 0f, 2f))
    }

    @Test
    public fun tailBoundsWorksWithoutStartPoint() {
        val b = CapturedInkTracker.tailScreenBounds(null, listOf(pt(5f, 5f)), 1f, 0f, 0f, 1f)!!
        assertEquals(5f - baseHalf - 1f, b.minX, 1e-4f)
    }

    @Test
    public fun screenToPageRoundTrip() {
        val page = StrokeBounds(10f, 20f, 30f, 40f)
        val screen = CapturedInkTracker.pageToScreenBounds(page, 2f, 100f, 50f)
        val back = CapturedInkTracker.screenToPageBounds(screen, 2f, 100f, 50f)
        assertEquals(page.minX, back.minX, 1e-4f)
        assertEquals(page.minY, back.minY, 1e-4f)
        assertEquals(page.maxX, back.maxX, 1e-4f)
        assertEquals(page.maxY, back.maxY, 1e-4f)
    }

    @Test
    public fun tailClearRegionIsSameForClearClipAndQuery() {
        // Regression for the 2px annulus bug class: the clear rect, the redraw clip
        // and the tracker query must all derive from ONE shared StrokeBounds. Emulate
        // what the surface does: compute once, then check all three consumers.
        val start = pt(4f, 8f, 200)
        val tail = listOf(pt(7f, 8f, 200), pt(9f, 10f, 200))
        val shared = CapturedInkTracker.tailScreenBounds(start, tail, 3f, 11f, 22f, 2f)!!
        val pageRect = CapturedInkTracker.screenToPageBounds(shared, 3f, 11f, 22f)
        // The page-space query rect, converted back to screen, must equal the clear rect.
        val roundTrip = CapturedInkTracker.pageToScreenBounds(pageRect, 3f, 11f, 22f)
        assertEquals(shared.minX, roundTrip.minX, 1e-3f)
        assertEquals(shared.maxY, roundTrip.maxY, 1e-3f)
    }

    @Test
    public fun predictionTailOverlappingOlderCapturedBatchIsRestored() {
        // Stroke drawn, then prediction extends BACK over earlier ink (self-doubling
        // motion, e.g. an "e"-shaped cursive). The older batch must be found by the
        // intersecting query for the tail clear region.
        val tracker = CapturedInkTracker()
        // Older captured batch: horizontal run at y=0 from x=0..30 (three 10-pt batches).
        tracker.append(listOf(pt(0f, 0f), pt(10f, 0f)))
        tracker.append(listOf(pt(10f, 0f), pt(20f, 0f)))
        tracker.append(listOf(pt(20f, 0f), pt(30f, 0f)))
        // Tail overlapping the middle of the older run (tail start at (28,1) folding back over y=0 region).
        val tailStart = pt(28f, 1f)
        val tail = listOf(pt(24f, 0.5f), pt(20f, 0.2f), pt(16f, 0f))
        val clearScreen = CapturedInkTracker.tailScreenBounds(tailStart, tail, 1f, 0f, 0f, 2f)!!
        val pageRect = CapturedInkTracker.screenToPageBounds(clearScreen, 1f, 0f, 0f)
        val hits = tracker.intersecting(pageRect)
        assertTrue("must restore the older batch at x=10..20", hits.any { b ->
            b.points.any { it.x == 10f } && b.points.any { it.x == 20f }
        })
        assertTrue("must restore the older batch at x=20..30", hits.any { b ->
            b.points.any { it.x == 20f } && b.points.any { it.x == 30f }
        })
    }

    @Test
    public fun curvedCapturedStrokeBatchIntersectingTailRegionIsRestored() {
        // Quarter-arc-like polyline; the tail region near the arc middle must find
        // the batch covering it.
        val tracker = CapturedInkTracker()
        tracker.append(listOf(pt(0f, 20f), pt(0.5f, 14f), pt(2f, 8.5f)))
        tracker.append(listOf(pt(2f, 8.5f), pt(5f, 4f), pt(9.5f, 1f)))
        tracker.append(listOf(pt(9.5f, 1f), pt(15f, 0f), pt(21f, 0f)))
        val tailStart = pt(19f, 0.2f)
        val tail = listOf(pt(15f, 0.5f), pt(11f, 2f)) // folding back over the arc's end
        val clearScreen = CapturedInkTracker.tailScreenBounds(tailStart, tail, 1f, 0f, 0f, 1f)!!
        val pageRect = CapturedInkTracker.screenToPageBounds(clearScreen, 1f, 0f, 0f)
        val hits = tracker.intersecting(pageRect)
        assertTrue("arc end batch must be restored", hits.any { b -> b.points.any { it.x == 9.5f && it.y == 1f } })
    }

    @Test
    public fun selfCrossingStrokeAllCrossingBatchesAreRestored() {
        val tracker = CapturedInkTracker()
        // Batch A: horizontal through origin. Batch B: vertical through origin.
        tracker.append(listOf(pt(-20f, 0f), pt(0f, 0f)))
        tracker.append(listOf(pt(0f, 0f), pt(20f, 0f)))
        tracker.append(listOf(pt(0f, -20f), pt(0f, 0f)))
        tracker.append(listOf(pt(0f, 0f), pt(0f, 20f)))
        // Tail region covering the crossing (around origin).
        val query = StrokeBounds(-2f, -2f, 2f, 2f)
        val hits = tracker.intersecting(query)
        assertEquals(4, hits.size)
    }

    @Test
    public fun repeatedPredictionReplacementQueriesAreStable() {
        val tracker = CapturedInkTracker()
        tracker.append(listOf(pt(0f, 0f), pt(10f, 0f)))
        val q = StrokeBounds(0f, -5f, 10f, 5f)
        val first = tracker.intersecting(q)
        val second = tracker.intersecting(q)
        val third = tracker.intersecting(q)
        assertEquals(first.size, second.size)
        assertEquals(second.size, third.size)
        assertEquals(1, tracker.batchCount)
    }

    @Test
    public fun predictionBecomingCapturedIsFoundByNextQuery() {
        // Prediction is drawn from the last captured point plus predicted points.
        // Once predicted points are captured (appended), the tracker holds them and
        // the next clear-restore query finds them.
        val tracker = CapturedInkTracker()
        tracker.append(listOf(pt(0f, 0f), pt(10f, 0f)))
        // Prediction replaced captured tail with real points: append the batch.
        tracker.append(listOf(pt(10f, 0f), pt(15f, 2f), pt(18f, 6f)))
        val hits = tracker.intersecting(StrokeBounds(9f, -3f, 19f, 9f))
        assertEquals(2, hits.size)
    }

    @Test
    public fun predictionRemovedImmediatelyBeforeCommitStillRestoresCapturedInk() {
        val tracker = CapturedInkTracker()
        tracker.append(listOf(pt(0f, 0f), pt(8f, 0f)))
        tracker.append(listOf(pt(8f, 0f), pt(9f, 0.1f)))
        // Predicted tail discarded (predicted == null path in drawLayer): the clear
        // still runs and captured ink underneath must be restorable. Simulate the
        // query the surface performs in clearTailRegion.
        val clear = CapturedInkTracker.tailScreenBounds(pt(9f, 0.1f), emptyList(), 1f, 0f, 0f, 2f)!!
        val hits = tracker.intersecting(CapturedInkTracker.screenToPageBounds(clear, 1f, 0f, 0f))
        assertEquals(2, hits.size)
    }

    @Test
    public fun batchMatchesDrawIncrementalCarryOverGeometry() {
        // The tracker stores exactly what drawIncremental draws: batch = subList(lastDrawn-1, size).
        // For a fresh stroke (lastDrawn == 0 -> from = 0) batch = all points.
        val tracker = CapturedInkTracker()
        val all = listOf(pt(0f, 0f), pt(5f, 0f), pt(10f, 0f))
        tracker.append(all)
        val batch = tracker.intersecting(StrokeBounds(-100f, -100f, 100f, 100f)).single()
        assertEquals(all, batch.points)
        // Bounds: x from 0..10, inflated by base half width.
        assertEquals(-baseHalf, batch.bounds.minX, 1e-4f)
        assertEquals(10f + baseHalf, batch.bounds.maxX, 1e-4f)
    }

    @Test
    public fun rebuildFullReplacesBatches() {
        val tracker = CapturedInkTracker()
        tracker.append(listOf(pt(0f, 0f), pt(1f, 0f)))
        tracker.append(listOf(pt(1f, 0f), pt(2f, 0f)))
        tracker.rebuildFull(listOf(pt(100f, 100f), pt(110f, 100f)))
        assertEquals(1, tracker.batchCount)
        assertTrue(tracker.intersecting(StrokeBounds(95f, 95f, 115f, 105f)).isNotEmpty())
        assertTrue(tracker.intersecting(StrokeBounds(0f, 0f, 2f, 2f)).isEmpty())
    }

    @Test
    public fun singlePointBatchIsTracked() {
        val tracker = CapturedInkTracker()
        tracker.rebuildFull(listOf(pt(7f, 9f, 128)))
        val hits = tracker.intersecting(StrokeBounds(6.9f, 8.9f, 7.1f, 9.1f))
        assertEquals(1, hits.size)
    }

    @Test
    public fun inkTransformStampChangesWithTransform() {
        val a = InkTransformStamp(1f, 0f, 0f)
        val b = InkTransformStamp(1f, 0f, 0f)
        val c = InkTransformStamp(1.5f, 0f, 0f)
        val d = InkTransformStamp(1f, 3f, 0f)
        val e = InkTransformStamp(1f, 0f, 3f)
        assertEquals(a, b)
        org.junit.Assert.assertNotEquals(a, c)
        org.junit.Assert.assertNotEquals(a, d)
        org.junit.Assert.assertNotEquals(a, e)
    }
}
