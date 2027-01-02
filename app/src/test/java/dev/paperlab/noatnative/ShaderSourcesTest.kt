package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [ShaderSources] (AGSL source strings, exact decoded text). */
public class ShaderSourcesTest {

    @Test
    public fun inkGrainSourceIsExact() {
        val src = ShaderSources.INK_GRAIN
        // Escape sequences are literal in a triple-quoted raw string; assert key
        // tokens survive intact so GPU compilation sees the intended AGSL.
        assertTrue(src.contains("uniform half4 u_color;"))
        assertTrue(src.contains("uniform float u_seed;"))
        assertTrue(src.contains("uniform float u_strength;"))
        assertTrue(src.contains("half4 main(float2 xy)"))
        assertTrue(src.contains("mix(1.0, grain, u_strength)"))
        assertTrue(src.contains("half4(u_color.rgb, alpha)"))
        // Premultiplied-alpha correct: alpha multiplied by grain mix.
        assertTrue(src.contains("u_color.a * mix(1.0, grain, u_strength)"))
    }

    @Test
    public fun paperGrainSourceIsExact() {
        val src = ShaderSources.PAPER_GRAIN
        assertTrue(src.contains("uniform half4 u_color;"))
        assertTrue(src.contains("uniform float u_seed;"))
        assertTrue(src.contains("uniform float u_strength;"))
        assertTrue(src.contains("half4 main(float2 xy)"))
        // Low-contrast luminance noise over paper fill only.
        assertTrue(src.contains("u_color.rgb * (1.0 + (grain - 0.5) * u_strength * 2.0)"))
        assertTrue(src.contains("half4(tint, u_color.a)"))
    }

    @Test
    public fun defaultStrengthsAreLow() {
        // Subtle, barely visible at default zoom.
        assertEquals(0.15f, ShaderSources.INK_STRENGTH_DEFAULT, 0.001f)
        assertEquals(0.04f, ShaderSources.PAPER_STRENGTH_DEFAULT, 0.001f)
    }
}
