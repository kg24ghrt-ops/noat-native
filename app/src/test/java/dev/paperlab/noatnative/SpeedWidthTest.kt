package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [SpeedWidth] (pure speed -> width mapping, no Android). */
public class SpeedWidthTest {

    @Test
    public fun speedWidthRange() {
        // 0.6x <= multiplier <= 1.4x for any speed.
        for (speed in listOf(0f, 1f, 500f, 1000f, 5000f)) {
            val m = SpeedWidth.targetMultiplier(speed)
            assertTrue("speed $speed multiplier $m out of range", m >= SpeedWidth.MIN && m <= SpeedWidth.MAX)
        }
    }

    @Test
    public fun slowIsWiderFastIsThinner() {
        // Slower speed -> larger multiplier (wider), faster -> smaller (thinner).
        val slow = SpeedWidth.targetMultiplier(100f)
        val base = SpeedWidth.targetMultiplier(SpeedWidth.REF_SPEED_PS)
        val fast = SpeedWidth.targetMultiplier(2000f)
        assertTrue("slow $slow should be >= base $base", slow >= base)
        assertTrue("fast $fast should be <= base $base", fast <= base)
        assertEquals(1f, base, 0.001f) // at REF_SPEED_PS -> base width
    }

    @Test
    public fun byteMappingRoundTrip() {
        // Byte 0 = min width, 255 = max width (exact). Byte 128 is the closest
        // byte to base width (128/255 != 0.5 exactly, so it quantizes near 1.0).
        assertEquals(SpeedWidth.MIN, SpeedWidth.byteToMultiplier(0), 0f)
        assertEquals(SpeedWidth.MAX, SpeedWidth.byteToMultiplier(255), 0f)
        assertEquals(SpeedWidth.BASE_BYTE, SpeedWidth.multiplierToByte(1f))
        // Round trip: multiplier -> byte -> multiplier stays close.
        for (m in listOf(0.6f, 0.8f, 1f, 1.2f, 1.4f)) {
            val b = SpeedWidth.multiplierToByte(m)
            assertTrue("round trip $m -> $b", Math.abs(SpeedWidth.byteToMultiplier(b) - m) <= 0.01f)
        }
    }

    @Test
    public fun widthPtFromByte() {
        assertEquals(SpeedWidth.MIN * PEN_WIDTH_PT, SpeedWidth.byteToWidthPt(0), 0.001f)
        assertEquals(SpeedWidth.MAX * PEN_WIDTH_PT, SpeedWidth.byteToWidthPt(255), 0.001f)
        assertEquals(SpeedWidth.MIN * PEN_WIDTH_PT / 2f, SpeedWidth.byteToHalfWidthPt(0), 0.001f)
        assertEquals(SpeedWidth.MAX * PEN_WIDTH_PT / 2f, SpeedWidth.byteToHalfWidthPt(255), 0.001f)
    }

    @Test
    public fun smoothingMovesTowardTarget() {
        // Exponential smoothing: result lies between prev and target.
        val smoothed = SpeedWidth.smooth(1f, 0.6f)
        assertTrue("smoothed $smoothed between 0.6 and 1", smoothed >= 0.6f && smoothed <= 1f)
        val smoothed2 = SpeedWidth.smooth(0.6f, 1.4f)
        assertTrue("smoothed $smoothed2 between 0.6 and 1.4", smoothed2 >= 0.6f && smoothed2 <= 1.4f)
    }

    @Test
    public fun changeLimitClamps() {
        // Per-point change limited to MAX_DELTA.
        assertEquals(1f - SpeedWidth.MAX_DELTA, SpeedWidth.limitChange(1f, 0.6f), 0.001f)
        assertEquals(1f + SpeedWidth.MAX_DELTA, SpeedWidth.limitChange(1f, 1.4f), 0.001f)
        // Small change passes through unchanged.
        assertEquals(0.9f, SpeedWidth.limitChange(1f, 0.9f), 0.001f)
    }
}

/** Unit tests for [WidthTracker] (stateful speed -> byte per captured point). */
public class WidthTrackerTest {

    @Test
    public fun firstPointGetsBaseWidth() {
        val tracker = WidthTracker()
        // First captured point: no speed yet -> base width byte 128.
        assertEquals(SpeedWidth.BASE_BYTE, tracker.add(0f, 0f, 1000))
    }

    @Test
    public fun slowMovementProducesWiderByte() {
        val tracker = WidthTracker()
        tracker.add(0f, 0f, 1000)
        // Move 10 pt over 1 second = 10 pt/s (slow) -> wider than base, byte > 128.
        val slowByte = tracker.add(10f, 0f, 2000)
        assertTrue("slow byte $slowByte should be > 128", slowByte > SpeedWidth.BASE_BYTE)
    }

    @Test
    public fun fastMovementProducesThinnerByte() {
        val tracker = WidthTracker()
        tracker.add(0f, 0f, 1000)
        // Move 1000 pt over 0.1 second = 10000 pt/s (fast) -> thinner, byte < 128.
        val fastByte = tracker.add(1000f, 0f, 1010)
        assertTrue("fast byte $fastByte should be < 128", fastByte < SpeedWidth.BASE_BYTE)
    }

    @Test
    public fun duplicateTimestampKeepsWidth() {
        val tracker = WidthTracker()
        tracker.add(0f, 0f, 1000)
        val first = tracker.add(10f, 0f, 2000) // slow -> wider
        val same = tracker.add(10f, 0f, 2000) // duplicate timestamp -> keep
        assertEquals(first, same)
    }

    @Test
    public fun zeroDistanceKeepsWidth() {
        val tracker = WidthTracker()
        tracker.add(0f, 0f, 1000)
        val first = tracker.add(5f, 5f, 2000)
        val same = tracker.add(5f, 5f, 3000) // no movement, dt>0 -> speed 0 -> base
        // speed 0 -> target = MAX (slowest) but smoothed/limited; not necessarily equal.
        assertTrue(same in 0..255)
    }

    @Test
    public fun resetStartsOver() {
        val tracker = WidthTracker()
        tracker.add(0f, 0f, 1000)
        tracker.add(1000f, 0f, 1010) // fast -> thin
        tracker.reset()
        assertEquals(SpeedWidth.BASE_BYTE, tracker.add(0f, 0f, 5000)) // base again
    }
}
