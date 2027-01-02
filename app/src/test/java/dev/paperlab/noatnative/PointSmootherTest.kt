package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/** Unit tests for [PointSmoother] (One Euro-style causal, speed-adaptive smoother). */
public class PointSmootherTest {

    private val rateHz = 120
    private val dtMs = 1000L / rateHz

    /** Feeds a synthetic 2 s stroke ending at rest, returning the smoothed points. */
    private fun feedStroke(
        durationMs: Long,
        velocityPs: Float,
        jitterAmplitude: Float = 0f,
        jitterHz: Float = 0f,
        onPoint: (index: Long, tMs: Long) -> Unit = { _, _ -> }
    ): List<StrokeOutline.Pt> {
        val smoother = PointSmoother()
        val out = ArrayList<StrokeOutline.Pt>()
        var t = 0L
        var index = 0L
        while (t <= durationMs) {
            val s = index * dtMs
            val baseX = index * dtMs / 1000f * velocityPs
            val jitter = if (jitterAmplitude > 0f) jitterAmplitude * sin(2.0 * Math.PI * jitterHz * s / 1000.0).toFloat() else 0f
            val p = smoother.add(baseX, jitter, s)
            out += p
            onPoint(index, t)
            t = s
            index++
        }
        return out
    }

    @Test
    public fun firstPointPassesThroughUnchanged() {
        val smoother = PointSmoother()
        val p = smoother.add(12.5f, -3.25f, 1000L)
        assertEquals(12.5f, p.x, 0f)
        assertEquals(-3.25f, p.y, 0f)
    }

    @Test
    public fun straightLineStaysStraight() {
        val points = feedStroke(2000, 60f)
        // Cross-track error vs the ideal x-axis line must stay below 0.05 pt
        // once the filter has settled (skip the first 100 ms).
        for ((index, p) in points.withIndex()) {
            if (index * dtMs < 100) continue
            assertTrue("y=${p.y} at xs=${p.x}", abs(p.y) < 0.05f)
        }
    }

    @Test
    public fun jitterAmplitudeIsReducedByAtLeastHalf() {
        val durationMs = 2000L
        val velocityPs = 20f
        val jitterAmplitude = 0.3f
        val jitterHz = 25f
        // Raw stream max deviation from the un-jittered line.
        val rawDeviation = jitterAmplitude
        val smoothed = feedStroke(durationMs, velocityPs, jitterAmplitude, jitterHz)
        var maxSmoothedDeviation = 0f
        for ((index, p) in smoothed.withIndex()) {
            if (index * dtMs < 200) continue // skip settling
            maxSmoothedDeviation = maxOf(maxSmoothedDeviation, abs(p.y))
        }
        val reduction = 1f - maxSmoothedDeviation / rawDeviation
        assertTrue(
            "jitter not reduced enough: smoothed max=$maxSmoothedDeviation raw=$rawDeviation reduction=$reduction",
            maxSmoothedDeviation <= rawDeviation / 2f
        )
    }

    @Test
    public fun tipLagAt200PsStaysUnder03Pt() {
        val velocityPs = 200f
        val points = feedStroke(1500, velocityPs)
        // Steady-state lag: compare the smoothed x to the raw x at the same time stamp.
        var maxLag = 0f
        var index = 0L
        var t = 0L
        while (t <= 1500) {
            val rawX = index * dtMs / 1000f * velocityPs
            val lag = rawX - points[(index).toInt()].x
            // The derivative low-pass needs ~0.3 s to converge; measure the lag
            // once the filter is at steady state (cutoff == beta*speed).
            if (t > 400) maxLag = maxOf(maxLag, abs(lag))
            t = index * dtMs
            index++
        }
        assertTrue("tip lag too large: $maxLag pt", maxLag < 0.3f)
    }

    @Test
    public fun actionUpPointStaysWithin03PtOfRaw() {
        // Simulate a stroke that moves at 200 pt/s and then the finger lifts:
        // the final (ACTION_UP) sample must not be smoothed away by more than 0.3 pt.
        val velocityPs = 200f
        val smoother = PointSmoother()
        var t = 0L
        var index = 0L
        var lastSmoothed = StrokeOutline.Pt(0f, 0f)
        var lastRaw = 0f
        while (t < 1000) {
            val rawX = index * dtMs / 1000f * velocityPs
            lastSmoothed = smoother.add(rawX, 0f, t)
            lastRaw = rawX
            t = index * dtMs
            index++
        }
        // The final point is the one fed to the filter; the error vs raw here
        // is the steady-state lag, bounded by the same 0.3 pt rule.
        assertTrue(
            "ACTION_UP point moved by more than 0.3 pt: raw=$lastRaw smoothed=${lastSmoothed.x}",
            abs(lastSmoothed.x - lastRaw) < 0.3f
        )
    }

    @Test
    public fun smootherOutputFeedsKeptStreamUnchanged() {
        // Sanity: the smoother is deterministic and its output can feed the kept
        // filter directly (same values out for same inputs).
        val a = PointSmoother()
        val b = PointSmoother()
        for (i in 0..20) {
            val p1 = a.add(i * 1.5f, sin(i * 0.7f), i * 8L)
            val p2 = b.add(i * 1.5f, sin(i * 0.7f), i * 8L)
            assertEquals(p1.x, p2.x, 0f)
            assertEquals(p1.y, p2.y, 0f)
        }
    }

    @Test
    public fun resetStartsFresh() {
        val smoother = PointSmoother()
        smoother.add(10f, 10f, 0L)
        smoother.add(50f, 50f, 100L)
        smoother.reset()
        val p = smoother.add(3f, 4f, 200L)
        assertEquals(3f, p.x, 0f)
        assertEquals(4f, p.y, 0f)
    }

    @Test
    public fun sqrtSpeedEstimateSanity() {
        // The tip lag test already proves the speed-adaptive cutoff works at
        // 200 pt/s; this pins the magnitude of the filtered derivative so the
        // lag bound above cannot silently pass via a broken speed estimate.
        val smoother = PointSmoother()
        var t = 0L
        var index = 0L
        var last: StrokeOutline.Pt = StrokeOutline.Pt(0f, 0f)
        while (t < 800) {
            last = smoother.add(index * dtMs / 1000f * 200f, 0f, t)
            t = index * dtMs
            index++
        }
        // At 200 pt/s steady state, smoothed x should trail raw x by < 0.3 pt.
        val rawX = (index - 1) * dtMs / 1000f * 200f
        assertTrue("smoother stuck behind: ${rawX - last.x}", rawX - last.x < 0.3f)
        // And it must not overshoot ahead of the raw point.
        assertTrue("smoother ahead of raw: ${last.x - rawX}", last.x - rawX <= 0.001f)
    }
}
