package dev.paperlab.noatnative.math

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import org.scilab.forge.jlatexmath.TeXIcon
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.awt.AndroidGraphics2D
import ru.noties.jlatexmath.awt.Color
import ru.noties.jlatexmath.awt.Insets

/**
 * Size of typeset math in page units (14 pt). The formula box is [width] wide,
 * [height] above the baseline and [depth] below it.
 */
class MathLayout(
    /** True width of the typeset box, page units. */
    val width: Float,
    /** True height of the typeset box above the baseline, page units. */
    val height: Float,
    /** True depth of the typeset box below the baseline, page units. */
    val depth: Float,
    /**
     * The typeset box: opaque to callers, only [MathEngine.draw] paints it.
     * Null for fallback layouts (invalid LaTeX or engine not ready).
     */
    internal val icon: TeXIcon? = null,
    /** The icon's insets (page units), needed to position [icon] at a given baseline. */
    internal val insets: Insets? = null,
    /**
     * True when this is a synthetic fallback box built from plain-text metrics
     * instead of a typeset box. Fallback layouts keep the item tappable, erasable
     * and cullable with real bounds while it draws as its plain source text.
     */
    val isFallback: Boolean = false
)

/**
 * Thin wrapper around jlatexmath-android (ru.noties:jlatexmath-android:0.2.0).
 * This is the ONLY class that touches the math library.
 *
 * - [warmUp] initializes the library (font loading from assets), parses a trivial
 *   formula and paints a representative formula once onto a scratch bitmap, all
 *   on a single background executor, then sets [isReady] and posts [onReady] to
 *   the MAIN thread (AGENTS rule 8). Only after that are fonts and the paint
 *   path considered warmed up.
 * - [layout] and [draw] must be called on the main thread and only after
 *   [isReady] is true; [layout] returns null for invalid LaTeX
 *   ([ParseException] is unchecked and is caught here).
 * - [draw] paints directly onto the supplied Canvas through the
 *   TeXIcon/AndroidGraphics2D layer with sub-unit precision: the library draws
 *   directly and keeps no bitmap cache, so the app's no-bitmap-caches rule is
 *   respected.
 *
 * Formulas are small ([MATH_SIZE_PT] = 14 pt), so layout per keystroke of a
 * live draft on the main thread is cheap enough.
 */
class MathEngine {

    private val executor =
        Executors.newSingleThreadExecutor { r -> Thread(r, "math-engine").apply { isDaemon = true } }
    /** Post warm-up completion back to the main thread (created lazily so constructing the engine
     * on a plain JVM does not touch the main looper). */
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    /** Reused across [draw] calls; its canvas is set per call (created lazily so constructing the
     * engine on a plain JVM does not touch Android Paint). */
    private val g2 by lazy { AndroidGraphics2D() }

    /** True once [warmUp] has initialized the library and painted a representative formula. */
    @Volatile
    var isReady: Boolean = false
        private set

    /**
     * Initializes the library (font loading), parses a trivial formula and paints a
     * representative formula (\\frac{a^2}{\sqrt{b}}+\\sum\\int\\alpha) once onto a
     * scratch 1x1 bitmap Canvas on a background thread, then sets [isReady] and
     * posts [onReady] to the main thread. Safe to call more than once; only the
     * first run initializes. Does not block the caller. The scratch bitmap is
     * recycled immediately after the warm-up paint.
     */
    fun warmUp(context: Context, onReady: () -> Unit) {
        executor.execute {
            // Fonts are loaded from assets on first use; init() must precede
            // any TeXFormula parse that touches them.
            JLatexMathAndroid.init(context)
            // Parse a trivial formula so font loading and the parse path are
            // exercised before [isReady] flips. Invalid input here cannot
            // happen ("x" is always valid), so swallow defensively.
            try {
                TeXFormula("x")
            } catch (_: Throwable) {
                // Swallow defensively: warm-up must never crash the caller. On failure
                // isReady still flips and items fall back to plain source text.
            }
            // Paint a representative formula onto a scratch bitmap to load the
            // font glyphs and exercise the TeXIcon -> AndroidGraphics2D paint
            // path before we consider the engine ready.
            try {
                val icon = TeXFormula("""\frac{a^2}{\sqrt{b}}+\sum_{i=1}^{n}\int\alpha""")
                    .TeXIconBuilder()
                    .setStyle(TeXConstants.STYLE_DISPLAY)
                    .setSize(MATH_SIZE_PT)
                    .setFGColor(Color.black)
                    .build()
                val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                val scratch = Canvas(bitmap)
                try {
                    g2.setCanvas(scratch)
                    icon.paintIcon(null, g2, 0, 0)
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Throwable) {
                // Swallow defensively: isReady still flips; callers build fallback
                // plain-text layouts, so math degrades gracefully instead of crashing.
            }
            mainHandler.post {
                isReady = true
                onReady()
            }
        }
    }

    /**
     * Typesets [latex] into a retained [MathLayout] at [MATH_SIZE_PT]. Returns
     * null when the engine is not ready yet or [latex] is not valid LaTeX.
     * Main thread only, after [isReady] (caller guarantees this).
     */
    fun layout(latex: String): MathLayout? {
        if (!isReady) return null
        return try {
            val formula = TeXFormula(latex)
            val icon = formula.TeXIconBuilder()
                .setStyle(TeXConstants.STYLE_DISPLAY)
                .setSize(MATH_SIZE_PT)
                .setFGColor(Color.black)
                .build()
            val insets = icon.insets
            // True box metrics (no insets, no rounding), page units = pt.
            val width = icon.getTrueIconWidth()
            val depth = icon.getTrueIconDepth()
            val height = icon.getTrueIconHeight() - depth
            MathLayout(width, height, depth, icon, insets)
        } catch (_: Throwable) {
            // Invalid LaTeX (or any engine fault): the caller builds a fallback
            // MathLayout so the item keeps real bounds and draws as plain source text.
            null
        }
    }

    /**
     * Paints [layout] onto [canvas] with its left edge at page x [x] and its
     * baseline at page y [baselineY]. Main thread only, after [isReady].
     * Keeps sub-unit precision: the integer part of the target offset goes to
     * paintIcon, the fractional part is applied via canvas translate, so the
     * baseline lands exactly on [baselineY] at any zoom. Paints through the
     * TeXIcon/AndroidGraphics2D layer directly onto the Canvas (no bitmap
     * cache), so the existing view transform (zoom/pan) applies to the formula
     * just like to any other page-space drawing.
     */
    fun draw(canvas: Canvas, layout: MathLayout, x: Float, baselineY: Float) {
        try {
            drawInner(canvas, layout, x, baselineY)
        } catch (_: Throwable) {
            // Never rethrow into the page draw path: math stays a no-op for this
            // item rather than crashing rendering. Layout fallbacks already handle
            // invalid formulas; this guards engine faults at paint time.
        }
    }

    private fun drawInner(canvas: Canvas, layout: MathLayout, x: Float, baselineY: Float) {
        val icon = layout.icon ?: return
        val insets = layout.insets
        val left: Float = (insets?.left ?: 0).toFloat()
        val top: Float = (insets?.top ?: 0).toFloat()
        val targetX: Float = x - left
        val targetY: Float = baselineY - top - layout.height
        val intX = targetX.toInt()
        val intY = targetY.toInt()
        val g2 = this.g2
        g2.setCanvas(canvas)
        canvas.save()
        canvas.translate(targetX - intX.toFloat(), targetY - intY.toFloat())
        icon.paintIcon(null, g2, intX, intY)
        canvas.restore()
    }
}

/** Typeset math size in page units (14 pt). */
const val MATH_SIZE_PT: Float = 14f
