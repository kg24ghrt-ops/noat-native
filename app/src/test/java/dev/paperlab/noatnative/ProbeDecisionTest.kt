package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Unit tests for [ProbeDecision] (pure probe decision, no Android). */
public class ProbeDecisionTest {

    private val currentKey = "fingerprint-abc#29"

    @Test
    public fun sdkBelow33IsUnsupported() {
        val d = ProbeDecision.decide(sdkInt = 24, cachedResult = null, cachedKey = null, currentKey = currentKey, crashFlag = false)
        assertEquals(ProbeDecision.Unsupported("api"), d)
    }

    @Test
    public fun api33ProbesNowWhenNeverProbed() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = null, cachedKey = null, currentKey = currentKey, crashFlag = false)
        assertSame(ProbeDecision.ProbeNow, d)
    }

    @Test
    public fun crashFlagUnsupportedPermanently() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = true, cachedKey = currentKey, currentKey = currentKey, crashFlag = true)
        assertEquals(ProbeDecision.Unsupported(ProbeDecision.PROBE_CRASHED_REASON), d)
    }

    @Test
    public fun sameKeyCrashFlagIsUnsupported() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = null, cachedKey = null, currentKey = currentKey, crashFlag = true, crashFlagKey = currentKey)
        assertEquals(ProbeDecision.Unsupported(ProbeDecision.PROBE_CRASHED_REASON), d)
    }

    @Test
    public fun nullKeyCrashFlagIsUnsupportedConservatively() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = true, cachedKey = currentKey, currentKey = currentKey, crashFlag = true, crashFlagKey = null)
        assertEquals(ProbeDecision.Unsupported(ProbeDecision.PROBE_CRASHED_REASON), d)
    }

    @Test
    public fun staleKeyCrashFlagProbesNow() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = null, cachedKey = null, currentKey = currentKey, crashFlag = true, crashFlagKey = "other-fingerprint#28")
        assertSame(ProbeDecision.ProbeNow, d)
    }

    @Test
    public fun staleKeyCrashFlagWithMatchingCacheUsesCached() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = false, cachedKey = currentKey, currentKey = currentKey, crashFlag = true, crashFlagKey = "other-fingerprint#28")
        assertSame(ProbeDecision.UseCached, d)
    }

    @Test
    public fun staleKeyCrashFlagWithMismatchedCacheProbesNow() {
        val d = ProbeDecision.decide(sdkInt = 33, cachedResult = true, cachedKey = "other-fingerprint#28", currentKey = currentKey, crashFlag = true, crashFlagKey = "other-fingerprint#29")
        assertSame(ProbeDecision.ProbeNow, d)
    }

    @Test
    public fun cachedKeyMatchesUsesCached() {
        val d = ProbeDecision.decide(
            sdkInt = 33,
            cachedResult = true,
            cachedKey = currentKey,
            currentKey = currentKey,
            crashFlag = false
        )
        assertSame(ProbeDecision.UseCached, d)
    }

    @Test
    public fun keyChangedProbesNow() {
        val d = ProbeDecision.decide(
            sdkInt = 33,
            cachedResult = true,
            cachedKey = "old-fingerprint#28",
            currentKey = currentKey,
            crashFlag = false
        )
        assertSame(ProbeDecision.ProbeNow, d)
    }

    @Test
    public fun nullCachedResultProbesNowEvenWithMatchingKey() {
        val d = ProbeDecision.decide(
            sdkInt = 33,
            cachedResult = null,
            cachedKey = currentKey,
            currentKey = currentKey,
            crashFlag = false
        )
        assertSame(ProbeDecision.ProbeNow, d)
    }

    @Test
    public fun minApiIs33() {
        assertEquals(33, ProbeDecision.MIN_API_FOR_AGSL)
    }
}
