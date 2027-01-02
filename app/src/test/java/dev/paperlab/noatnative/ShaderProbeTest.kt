package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure parts of [ShaderProbe] (no Android types). */
public class ShaderProbeTest {

    @Test
    public fun cacheKeyJoinsFingerprintAndVersionCode() {
        assertEquals("abc123:42", ShaderProbe.cacheKey("abc123", 42))
    }

    @Test
    public fun cacheKeyIsStableForSameInputs() {
        assertEquals(ShaderProbe.cacheKey("fp", 7), ShaderProbe.cacheKey("fp", 7))
    }

    @Test
    public fun cacheKeyDiffersWhenFingerprintChanges() {
        assertTrue(ShaderProbe.cacheKey("fp-a", 7) != ShaderProbe.cacheKey("fp-b", 7))
    }

    @Test
    public fun cacheKeyDiffersWhenVersionCodeChanges() {
        assertTrue(ShaderProbe.cacheKey("fp", 7) != ShaderProbe.cacheKey("fp", 8))
    }

    @Test
    public fun probeLogLineFormatsSupported() {
        assertEquals(
            "sdk=35 device=Xiaomi 22071219SC result=supported reason=render ok",
            probeLogLine(35, "Xiaomi", "22071219SC", supported = true, reason = "render ok")
        )
    }

    @Test
    public fun probeLogLineFormatsUnsupported() {
        assertEquals(
            "sdk=28 device=Google Pixel result=unsupported reason=api",
            probeLogLine(28, "Google", "Pixel", supported = false, reason = "api")
        )
    }

    @Test
    public fun probeLogLineCarriesReasonVerbatim() {
        assertEquals(
            "sdk=33 device=samsung SM-G991B result=unsupported reason=timeout",
            probeLogLine(33, "samsung", "SM-G991B", supported = false, reason = "timeout")
        )
        assertEquals(
            "sdk=33 device=samsung SM-G991B result=unsupported reason=exception",
            probeLogLine(33, "samsung", "SM-G991B", supported = false, reason = "exception")
        )
    }
}
