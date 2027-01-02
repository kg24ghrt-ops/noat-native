package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [LiveSegmentQueue] (pure SPSC queue, no Android). */
public class LiveSegmentQueueTest {

    @Test
    public fun offerAndPollPreserveOrder() {
        val q = LiveSegmentQueue(4)
        assertTrue(q.isEmpty)
        assertEquals(0, q.size)
        assertTrue(q.offer(PageSegment(0f, 0f, 1f, 1f)))
        assertTrue(q.offer(PageSegment(1f, 1f, 2f, 2f)))
        assertTrue(q.offer(PageSegment(2f, 2f, 3f, 3f)))
        assertFalse(q.isEmpty)
        assertEquals(3, q.size)
        assertEquals(PageSegment(0f, 0f, 1f, 1f), q.poll())
        assertEquals(PageSegment(1f, 1f, 2f, 2f), q.poll())
        assertEquals(PageSegment(2f, 2f, 3f, 3f), q.poll())
        assertNull(q.poll())
        assertTrue(q.isEmpty)
        assertEquals(0, q.size)
    }

    @Test
    public fun fullQueueRejectsFurtherOffers() {
        val q = LiveSegmentQueue(2)
        assertTrue(q.offer(PageSegment(0f, 0f, 1f, 1f)))
        assertTrue(q.offer(PageSegment(1f, 1f, 2f, 2f)))
        assertTrue(q.isFull)
        assertFalse(q.offer(PageSegment(2f, 2f, 3f, 3f))) // dropped: queue full
        assertEquals(2, q.size)
        // After consuming one, space frees up.
        q.poll()
        assertTrue(q.offer(PageSegment(3f, 3f, 4f, 4f)))
        assertEquals(PageSegment(1f, 1f, 2f, 2f), q.poll())
        assertEquals(PageSegment(3f, 3f, 4f, 4f), q.poll())
    }

    @Test
    public fun clearEmptiesQueue() {
        val q = LiveSegmentQueue(4)
        q.offer(PageSegment(0f, 0f, 1f, 1f))
        q.offer(PageSegment(1f, 1f, 2f, 2f))
        q.clear()
        assertTrue(q.isEmpty)
        assertEquals(0, q.size)
        assertNull(q.poll())
    }

    @Test
    public fun ringBufferWrapsAround() {
        val q = LiveSegmentQueue(3)
        q.offer(PageSegment(0f, 0f, 1f, 1f))
        q.offer(PageSegment(1f, 1f, 2f, 2f))
        q.offer(PageSegment(2f, 2f, 3f, 3f)) // full now
        q.poll() // consume index 0
        q.poll() // consume index 1
        q.offer(PageSegment(3f, 3f, 4f, 4f)) // wraps to index 0
        q.offer(PageSegment(4f, 4f, 5f, 5f)) // wraps to index 1
        assertEquals(PageSegment(2f, 2f, 3f, 3f), q.poll())
        assertEquals(PageSegment(3f, 3f, 4f, 4f), q.poll())
        assertEquals(PageSegment(4f, 4f, 5f, 5f), q.poll())
        assertNull(q.poll())
    }

    @Test
    public fun invalidCapacityThrows() {
        var threw = false
        try {
            LiveSegmentQueue(0)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("capacity 0 must throw", threw)
    }

    @Test
    public fun segmentWidthBytesPreservedThroughQueue() {
        // Width bytes flow from captured points into PageSegment and survive
        // offer/poll — the render thread draws variable width, not BASE_BYTE.
        val seg = PageSegment(10f, 20f, 30f, 40f, startWidth = 200, endWidth = 255)
        val q = LiveSegmentQueue(4)
        assertTrue(q.offer(seg))
        val polled = q.poll()!!
        assertEquals(200, polled.startWidth)
        assertEquals(255, polled.endWidth)
        assertEquals(10f, polled.startX, 0.001f)
        assertEquals(20f, polled.startY, 0.001f)
        assertEquals(30f, polled.endX, 0.001f)
        assertEquals(40f, polled.endY, 0.001f)
    }

    @Test
    public fun offerFailureIsExplicitAndNeverSilentlyDropsWithoutReturn() {
        // Issue #7: queue insertion failure is communicated via the Boolean return.
        // Callers must check the return value; FrontBufferedLiveSurface retains
        // overflow segments in overflowSegments so they are still drawn.
        val q = LiveSegmentQueue(1)
        assertTrue(q.offer(PageSegment(0f, 0f, 1f, 1f)))
        assertTrue(q.isFull)
        val rejected = q.offer(PageSegment(2f, 2f, 3f, 3f))
        assertFalse("queue-full offer must return false", rejected)
        assertEquals(1, q.size)
        // The rejected segment is NOT in the queue — the caller must handle it
        // (backpressure, overflow buffer, or diagnostic). Silent discard is impossible
        // because the return value is the only signal.
        assertEquals(PageSegment(0f, 0f, 1f, 1f), q.poll())
        assertNull(q.poll())
    }
}
