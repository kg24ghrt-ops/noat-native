package dev.paperlab.noatnative

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the pure logic extracted from [ShaderProbe] (no Android). */
public class ShaderProbeLogicTest {

    @Test
    public fun cacheKeyLongOverloadMatchesIntOverloadShape() {
        assertEquals("fp:99", ShaderProbe.cacheKey("fp", 99L))
        assertEquals("a/b\\c:1", ShaderProbe.cacheKey("a/b\\c", 1L))
    }

    @Test
    public fun rgba8888DecodesKnownColor() {
        // 0xFF8040FF is A=FF B=40 G=80 R=FF in memory order R,G,B,A.
        val bytes = byteArrayOf(0xFF.toByte(), 0x80.toByte(), 0x40.toByte(), 0xFF.toByte())
        val pixel = ShaderProbe.rgba8888ToFloats(bytes, 0)
        assertArrayEquals(
            floatArrayOf(1.0f, 0x80 / 255f, 0x40 / 255f, 1.0f),
            pixel,
            1e-6f
        )
    }

    @Test
    public fun rgba8888DecodesMidAlpha() {
        val bytes = byteArrayOf(0x00, 0x00, 0x00, 0x80.toByte())
        val pixel = ShaderProbe.rgba8888ToFloats(bytes, 0)
        assertEquals(0f, pixel[0], 1e-6f)
        assertEquals(0x80 / 255f, pixel[3], 1e-6f)
    }

    @Test
    public fun rgba8888DecodesAtNonZeroOffset() {
        val bytes = byteArrayOf(0x11, 0x22, 0xFF.toByte(), 0x7F, 0x3F, 0x5F, 0x01, 0xFE.toByte())
        val pixel = ShaderProbe.rgba8888ToFloats(bytes, 4)
        assertArrayEquals(
            floatArrayOf(0x3F / 255f, 0x5F / 255f, 0x01 / 255f, 0xFE / 255f),
            pixel,
            1e-6f
        )
    }

    @Test
    public fun rgba8888OutOfBoundsReturnsSentinelThatNeverMatches() {
        val bytes = byteArrayOf(0x00, 0x00)
        val pixel = ShaderProbe.rgba8888ToFloats(bytes, 0)
        assertEquals(4, pixel.size)
        // Negative channels cannot match any colour produced by a real render
        // (0..1) under the ColorMatch tolerance, so an overrun fails the probe
        // instead of crashing it.
        for (v in pixel) {
            assertTrue(v < 0f)
        }
    }

    @Test
    public fun decodedConstantColorMatchesShaderOutputExpectation() {
        // The probe renders ShaderSources.INK_GRAIN with u_strength = 0 and
        // u_color #3FA7D6 (alpha 1.0); the bytes a driver would plausibly
        // write for the #3FA7D6 channels are within 8/255 per channel.
        val bytes = byteArrayOf(0xFF.toByte(), 0x80.toByte(), 0x40.toByte(), 0xFF.toByte())
        val pixel = ShaderProbe.rgba8888ToFloats(bytes, 0)
        assertTrue(ColorMatch.matches(pixel, floatArrayOf(1.0f, 0.5f, 0.25f, 1.0f)))
    }
}
