package dev.paperlab.noatnative

/**
 * AGSL source strings for ink and paper grain shaders.
 *
 * Strings only: no Android types, no RuntimeShader instantiation. The ink grain
 * computes real value noise in PAGE-SPACE local coordinates so the grain
 * scales with zoom like paper; output is opaque black with an alpha multiplied
 * by the grain, so the stroke stays black with subtle per-pixel variation. The
 * paper grain modulates the paper fill's luminance. Both shaders use 32-bit
 * float math only.
 *
 * Each shader is created ONCE per process and reused; uniforms are updated only
 * on change. Creation happens in try/catch(Throwable).
 */
object ShaderSources {

    /** Shared noise implementation (float-only value noise). */
    private const val NOISE = """
        float hash(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 24634.6345);
        }

        float valueNoise(float2 p) {
            float2 lattice = floor(p);
            float2 f = fract(p);
            float2 u = smoothstep(0.0, 1.0, f);
            float a = hash(lattice);
            float b = hash(lattice + float2(1.0, 0.0));
            float c = hash(lattice + float2(0.0, 1.0));
            float d = hash(lattice + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }
    """

    /** AGSL fragment shader for ink grain (stroke decoration). */
    val INK_GRAIN = """
        uniform float4 u_color;
        uniform float u_seed;
        uniform float u_strength;

        ${NOISE}
        float4 main(float2 xy) {
            // Two octaves in page-space local coordinates:
            // fine grain (~0.33 pt cells) and soft mottling (~3 pt cells).
            float fine = valueNoise(xy * 3.0 + float2(u_seed));
            float mottle = valueNoise(xy * 0.35 + float2(u_seed));
            float n = 0.65 * fine + 0.35 * mottle;
            float alpha = min(u_color.a * (1.0 - u_strength * n), 1.0);
            return float4(0.0, 0.0, 0.0, alpha);
        }
    """.trimIndent()

    /** AGSL fragment shader for paper grain (paper fill only). */
    val PAPER_GRAIN = """
        uniform float4 u_color;
        uniform float u_seed;
        uniform float u_strength;

        ${NOISE}
        float4 main(float2 xy) {
            // Low-contrast luminance noise over the paper fill only (single octave).
            float n = valueNoise(xy + float2(u_seed));
            float3 tint = u_color.rgb * (1.0 + (n - 0.5) * u_strength * 2.0);
            return float4(tint, u_color.a);
        }
    """.trimIndent()

    /** Default ink grain strength: subtle, barely visible at default zoom (~0.12; mean alpha >= ~0.93). */
    const val INK_STRENGTH_DEFAULT: Float = 0.12f

    /** Default paper grain strength: very low contrast (~0.04). */
    const val PAPER_STRENGTH_DEFAULT: Float = 0.04f
}
