package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for FrameStatsTracker. */
public class FrameStatsTrackerTest {

    @Test
    public fun emptySnapshotReturnsSentinels() {
        val t = FrameStatsTracker()
        val s = t.snapshot()
        assertEquals(-1.0, s.firstDrawFrameMs, 0.001)
        assertEquals(0, s.frameCount)
        assertEquals(0, s.totalFrames)
        assertEquals(0, s.jankFrames)
    }

    @Test
    public fun firstDrawFrameExcludedFromPercentilesAndJank() {
        val t = FrameStatsTracker()
        t.onFrame(100.0, true) // first draw: tracked separately, excluded from percentiles
        t.onFrame(10.0, false)
        t.onFrame(20.0, false)
        t.onFrame(30.0, false)
        val s = t.snapshot()
        assertEquals(100.0, s.firstDrawFrameMs, 0.001)
        assertEquals(20.0, s.p50Ms, 0.001)
        assertEquals(30.0, s.p90Ms, 0.001)
        assertEquals(30.0, s.p99Ms, 0.001)
        assertEquals(30.0, s.worstMs, 0.001)
        assertEquals(3, s.frameCount)
        assertEquals(4, s.totalFrames)
        assertEquals(2, s.jankFrames) // 20.0 and 30.0 are both over 16.7 ms
        assertEquals(66.67, s.jankPercent, 0.01) // 2 jank of 3 measured frames
    }

    @Test
    public fun jankFramesAndPercent() {
        val t = FrameStatsTracker()
        t.onFrame(20.0, false) // jank > 16.7
        t.onFrame(10.0, false)
        t.onFrame(10.0, false)
        val s = t.snapshot()
        assertEquals(1, s.jankFrames)
        assertEquals(3, s.totalFrames)
        assertEquals(33.33, s.jankPercent, 0.01)
    }

    @Test
    public fun jankPercentExcludesFirstDrawFrame() {
        val t = FrameStatsTracker()
        t.onFrame(100.0, true) // first draw: counts toward totalFrames, not the jank denominator
        t.onFrame(20.0, false) // jank
        t.onFrame(10.0, false)
        t.onFrame(10.0, false)
        val s = t.snapshot()
        assertEquals(4, s.totalFrames)
        assertEquals(1, s.jankFrames)
        assertEquals(33.33, s.jankPercent, 0.01) // 1 jank of 3 measured frames
    }

    @Test
    public fun ringBufferKeepsLast2000Frames() {
        val t = FrameStatsTracker()
        repeat(2500) { t.onFrame(5.0, false) }
        val s = t.snapshot()
        assertEquals(2000, s.frameCount)
        assertEquals(2500, s.totalFrames)
        assertEquals(5.0, s.p99Ms, 0.001)
    }

    @Test
    public fun resetClearsAllCounters() {
        val t = FrameStatsTracker()
        t.onFrame(10.0, false)
        t.onFrame(20.0, true)
        t.reset()
        val s = t.snapshot()
        assertEquals(-1.0, s.firstDrawFrameMs, 0.001)
        assertEquals(0, s.frameCount)
        assertEquals(0, s.totalFrames)
    }

    @Test
    public fun buildJsonProducesValidFlatJson() {
        val stats = FrameStats(1.5, 2.5, 3.5, 4.5, 10, 100, 3, 30.0, 0.5)
        val json = ResultsCopier.buildJson(stats, 50L, 7, 100, 80, 21, 1234L, 10L, 3L, 2L, 5L, 2000L)
        assertTrue(json.startsWith("{"))
        assertTrue(json.endsWith("}"))
        assertTrue("exactly one opening brace", json.count { it == '{' } == 1)
        assertTrue("exactly one closing brace", json.count { it == '}' } == 1)
        assertFalse("no premature close", json.contains("},"))
        val keys = listOf(
            "p50Ms", "p90Ms", "p99Ms", "worstMs", "frameCount",
            "totalFrames", "jankFrames", "jankPercent", "firstDrawFrameMs",
            "inputDelayMs", "strokeCount", "pointCountRaw",
            "pointCountKept", "chunkCount", "pssKb", "saveMs", "encodeMs", "writeMs",
            "loadMs", "fileBytes"
        )
        for (key in keys) {
            // Each key appears exactly once as "key":.
            assertTrue("key $key exactly once", json.split("\"$key\":").size - 1 == 1)
        }
    }
}
