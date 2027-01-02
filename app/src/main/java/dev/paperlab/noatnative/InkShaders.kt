package dev.paperlab.noatnative

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader

/**
 * Shared [Paint]s backed by the AGSL [RuntimeShader]s from [ShaderSources].
 *
 * One process-wide paint each for ink grain and paper grain; the underlying
 * [RuntimeShader] is created exactly once per process and reused, with a
 * constant seed. Uniforms are set once at creation; nothing here allocates
 * per frame.
 *
 * Both accessors return null when shaders are unavailable (kill switch off,
 * probe not succeeded yet, or a prior draw-time failure disabled them), and
 * never throw: callers fall back to the plain paint. Ink is always black on
 * cream paper regardless of theme.
 */
object InkShaders {

    /** Constant ink-grain seed (one shader, constant seed for the whole process). */
    private const val INK_SEED: Float = 1337f

    /** Constant paper-grain seed. */
    private const val PAPER_SEED: Float = 7331f

    /** Ink grain strength: subtle, barely visible at default zoom. Mean alpha stays >= ~0.93. */
    private const val INK_STRENGTH: Float = ShaderSources.INK_STRENGTH_DEFAULT

    /** Paper grain strength: very low contrast. */
    private const val PAPER_STRENGTH: Float = ShaderSources.PAPER_STRENGTH_DEFAULT

    /** Ink color: always opaque black, in every theme. */
    private const val INK_COLOR: Int = 0xFF000000.toInt()

    private const val UNIFORM_COLOR = "u_color"
    private const val UNIFORM_SEED = "u_seed"
    private const val UNIFORM_STRENGTH = "u_strength"

    @Volatile
    private var inkPaint: Paint? = null

    @Volatile
    private var paperPaint: Paint? = null

    /**
     * The shared ink paint (black, ink-grain shader), or null when shaders
     * are unavailable. Created on first call; never throws — creation
     * failures disable shaders and return null.
     */
    fun inkPaint(): Paint? {
        if (!ShaderSupport.enabled || !ShaderDecision.ENABLE_SHADERS) return null
        inkPaint?.let { return it }
        return synchronized(this) {
            inkPaint ?: runCatching {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = createShader(ShaderSources.INK_GRAIN, INK_COLOR, INK_SEED, INK_STRENGTH)
                }
            }.getOrElse {
                ShaderSupport.onShaderFailure()
                null
            }.also { inkPaint = it }
        }
    }

    /**
     * The shared paper paint (cream [paperColor], paper-grain shader), or null
     * when shaders are unavailable. Created on first call with [paperColor] and
     * reused thereafter: only one paper colour exists per process (theme-independent
     * cream); a later call with a different colour returns the cached paint.
     * Never throws — creation failures disable shaders and return null.
     */
    fun paperPaint(paperColor: Int): Paint? {
        if (!ShaderSupport.enabled || !ShaderDecision.ENABLE_SHADERS) return null
        paperPaint?.let { return it }
        return synchronized(this) {
            paperPaint ?: runCatching {
                Paint().apply {
                    shader = createShader(ShaderSources.PAPER_GRAIN, paperColor, PAPER_SEED, PAPER_STRENGTH)
                }
            }.getOrElse {
                ShaderSupport.onShaderFailure()
                null
            }.also { paperPaint = it }
        }
    }

    /** Creates a [RuntimeShader] and sets the constant uniforms once. */
    private fun createShader(source: String, color: Int, seed: Float, strength: Float): RuntimeShader =
        RuntimeShader(source).apply {
            setColorUniform(UNIFORM_COLOR, color)
            setFloatUniform(UNIFORM_SEED, seed)
            setFloatUniform(UNIFORM_STRENGTH, strength)
        }

    /** Sets [name] to an opaque argb color as a float4 uniform. */
    private fun RuntimeShader.setColorUniform(name: String, color: Int) {
        setFloatUniform(
            name,
            Color.red(color) / 255f,
            Color.green(color) / 255f,
            Color.blue(color) / 255f,
            Color.alpha(color) / 255f
        )
    }
}
