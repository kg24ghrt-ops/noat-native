package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [PredictionWindow] (pure window selection, no Android). */
public class PredictionWindowTest {

    @Test
    public fun fewerPointsThanMaxReturnsAllAsRecent() {
        val w: PredictionWindowResult = PredictionWindow.select(totalPoints = 5, maxRecentPoints = 60, maxTailPoints = 8)
        assertEquals(0, w.recentFrom)
        assertEquals(5, w.recentCount)
        assertEquals(8, w.tailCount)
        assertEquals(13, w.totalCount)
    }

    @Test
    public fun morePointsThanMaxCapsRecentCount() {
        val w: PredictionWindowResult = PredictionWindow.select(totalPoints = 500, maxRecentPoints = 60, maxTailPoints = 8)
        assertEquals(440, w.recentFrom) // 500 - 60
        assertEquals(60, w.recentCount)
        assertEquals(8, w.tailCount)
        assertEquals(68, w.totalCount)
    }

    @Test
    public fun emptyStrokeHasZeroRecent() {
        val w: PredictionWindowResult = PredictionWindow.select(totalPoints = 0, maxRecentPoints = 60, maxTailPoints = 8)
        assertEquals(0, w.recentFrom)
        assertEquals(0, w.recentCount)
        assertEquals(8, w.tailCount)
        assertEquals(8, w.totalCount)
    }

    @Test
    public fun tailIsBoundedRegardlessOfStrokeLength() {
        val short: PredictionWindowResult = PredictionWindow.select(10, 60, 8)
        val long: PredictionWindowResult = PredictionWindow.select(10_000, 60, 8)
        assertEquals(8, short.tailCount)
        assertEquals(8, long.tailCount)
        // totalCount is bounded: for a short stroke it's recent+tail; for a long
        // stroke it's capped at maxRecent + maxTail.
        assertEquals(18, short.totalCount) // 10 recent + 8 tail
        assertEquals(68, long.totalCount)  // 60 recent + 8 tail (capped)
    }

    @Test
    public fun zeroTailMeansRecentOnly() {
        val w: PredictionWindowResult = PredictionWindow.select(totalPoints = 100, maxRecentPoints = 30, maxTailPoints = 0)
        assertEquals(70, w.recentFrom)
        assertEquals(30, w.recentCount)
        assertEquals(0, w.tailCount)
        assertEquals(30, w.totalCount)
    }

    @Test
    public fun defaultConstantsArePositive() {
        assertEquals(60, PredictionWindow.DEFAULT_MAX_RECENT_POINTS)
        assertEquals(8, PredictionWindow.DEFAULT_MAX_TAIL_POINTS)
    }
}
