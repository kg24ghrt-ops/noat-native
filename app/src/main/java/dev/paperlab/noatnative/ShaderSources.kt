package dev.paperlab.noatnative

/**
 * AGSL source strings for ink and paper grain shaders.
 *
 * Strings only: no Android types, no RuntimeShader instantiation. The ink grain
 * computes hash/value-noise grain in PAGE-SPACE local coordinates so the grain
 * scales with zoom like paper; output = color with alpha multiplied by
 * mix(1.0, grain, strength), premultiplied-alpha correct. The paper grain is a
 * very low-contrast luminance noise over the paper fill only.
 *
 * Each shader is created ONCE per process and reused; uniforms are updated only
 * on change. Creation happens in try/catch(Throwable).
 */
object ShaderSources {

    /** AGSL fragment shader for ink grain (stroke decoration). */
    val INK_GRAIN = """
        uniform half4 u_color;
        uniform float u_seed;
        uniform float u_strength;

        half4 main(float2 xy) {
            // Hash/value-noise grain in page-space local coordinates.
            half2 p = xy * 0.01;
            half3 p3 = fract(half3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            p3 += dot(p3, p3.yzx + 33.33);
            half grain = fract((p3.x + p3.y + p3.z) * u_seed * 0.02 + 43758.5453);
            half alpha = u_color.a * mix(1.0, grain, u_strength);
            return half4(u_color.rgb, alpha);
        }
    """.trimIndent()

    /** AGSL fragment shader for paper grain (paper fill only). */
    val PAPER_GRAIN = """
        uniform half4 u_color;
        uniform float u_seed;
        uniform float u_strength;

        half4 main(float2 xy) {
            half2 p = xy * 0.01;
            half3 p3 = fract(half3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            p3 += dot(p3, p3.yzx + 33.33);
            half grain = fract((p3.x + p3.y + p3.z) * u_seed * 0.02 + 43758.5453);
            // Very low-contrast luminance noise over the paper fill only.
            half3 tint = u_color.rgb * (1.0 + (grain - 0.5) * u_strength * 2.0);
            return half4(tint, u_color.a);
        }
    """.trimIndent()

    /** Default ink grain strength: subtle, barely visible at default zoom. */
    const val INK_STRENGTH_DEFAULT: Float = 0.08f

    /** Default paper grain strength: very low contrast (~0.04). */
    const val PAPER_STRENGTH_DEFAULT: Float = 0.04f
}
