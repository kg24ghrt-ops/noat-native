package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [ShaderSources] (AGSL source strings, exact decoded text). */
public class ShaderSourcesTest {

    @Test
    public fun inkGrainSourceIsFloatOnlyValueNoise() {
        val src = ShaderSources.INK_GRAIN
        // Uniform API (float4, float uniforms) — no half anywhere.
        assertTrue(src.contains("uniform float4 u_color;"))
        assertTrue(src.contains("uniform float u_seed;"))
        assertTrue(src.contains("uniform float u_strength;"))
        assertTrue(src.contains("float4 main(float2 xy)"))
        // Real value noise: lattice, smoothstep interpolation, hashed corners.
        assertTrue(src.contains("floor("))
        assertTrue(src.contains("fract("))
        assertTrue(src.contains("smoothstep(0.0, 1.0, f)"))
        assertTrue(src.contains("mix("))
        // Two octaves in page-space local coordinates with the seed offset.
        assertTrue(src.contains("xy * 3.0"))
        assertTrue(src.contains("xy * 0.35"))
        assertTrue(src.contains("float2(u_seed)"))
        // n = 0.65*fine + 0.35*mottle
        assertTrue(src.contains("0.65 * fine"))
        assertTrue(src.contains("0.35 * mottle"))
        // Opaque black RGB always; alpha = u_color.a * (1 - u_strength * n), clamped to <= 1.
        assertTrue(src.contains("float4(0.0, 0.0, 0.0, alpha)"))
        assertTrue(src.contains("u_color.a * (1.0 - u_strength * n)"))
        assertTrue(src.contains("min(") || src.contains("clamp("))
    }

    @Test
    public fun paperGrainSourceIsFloatOnlyValueNoise() {
        val src = ShaderSources.PAPER_GRAIN
        assertTrue(src.contains("uniform float4 u_color;"))
        assertTrue(src.contains("uniform float u_seed;"))
        assertTrue(src.contains("uniform float u_strength;"))
        assertTrue(src.contains("float4 main(float2 xy)"))
        assertTrue(src.contains("floor("))
        assertTrue(src.contains("smoothstep(0.0, 1.0, f)"))
        assertTrue(src.contains("mix("))
        // Low-contrast luminance noise over paper fill only, single octave.
        assertTrue(src.contains("u_color.rgb * (1.0 + (n - 0.5) * u_strength * 2.0)"))
        assertTrue(src.contains("float4(tint, u_color.a)"))
        // Single octave: no fine/mottle blend in the paper shader.
        assertFalse(src.contains("0.65"))
        assertFalse(src.contains("mottle"))
    }

    @Test
    public fun noHalfPrecisionAnywhere() {
        assertFalse(ShaderSources.INK_GRAIN.contains("half"))
        assertFalse(ShaderSources.PAPER_GRAIN.contains("half"))
    }

    @Test
    public fun noMagicPrecisionConstantAnywhere() {
        assertFalse(ShaderSources.INK_GRAIN.contains("43758"))
        assertFalse(ShaderSources.PAPER_GRAIN.contains("43758"))
    }

    @Test
    public fun defaultStrengthsAreLow() {
        // Subtle, barely visible at default zoom.
        assertEquals(0.12f, ShaderSources.INK_STRENGTH_DEFAULT, 0.001f)
        assertEquals(0.04f, ShaderSources.PAPER_STRENGTH_DEFAULT, 0.001f)
    }
}
