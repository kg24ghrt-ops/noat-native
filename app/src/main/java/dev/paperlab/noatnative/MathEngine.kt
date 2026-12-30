package dev.paperlab.noatnative

import android.content.Context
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
     * Null in test-built layouts (the library is not unit-tested).
     */
    internal val icon: TeXIcon? = null,
    /** The icon's insets (page units), needed to position [icon] at a given baseline. */
    internal val insets: Insets? = null
)

/**
 * Thin wrapper around jlatexmath-android (ru.noties:jlatexmath-android:0.2.0).
 * This is the ONLY class that touches the math library.
 *
 * - [warmUp] initializes the library (font loading from assets) on a single
 *   background executor, parses a trivial formula, then sets [isReady] and
 *   posts [onReady] to the MAIN thread (AGENTS rule 8).
 * - [layout] and [draw] must be called on the main thread and only after
 *   [isReady] is true; [layout] returns null for invalid LaTeX ([ParseException]
 *   is unchecked and is caught here).
 * - [draw] paints directly onto the supplied Canvas through the
 *   TeXIcon/AndroidGraphics2D layer: the library draws directly and keeps no
 *   bitmap cache, so the app's no-bitmap-caches rule is respected.
 *
 * Formulas are small ([MATH_SIZE_PT] = 14 pt), so layout per keystroke of a
 * live draft on the main thread is cheap enough.
 */
class MathEngine {

    private val executor =
        Executors.newSingleThreadExecutor { r -> Thread(r, "math-engine").apply { isDaemon = true } }
    /** Post warm-up completion back to the main thread. */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** True once [warmUp] has initialized the library and parsed a trivial formula. */
    @Volatile
    var isReady: Boolean = false
        private set

    /**
     * Initializes the library (font loading) and parses a trivial formula on a
     * background thread, then sets [isReady] and posts [onReady] to the main
     * thread. Safe to call more than once; only the first run initializes.
     * Does not block the caller.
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
            } catch (_: Exception) {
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
        } catch (_: Exception) {
            // Invalid LaTeX: the caller falls back to drawing the source as
            // plain text so an item is never invisible.
            null
        }
    }

    /**
     * Paints [layout] onto [canvas] with its left edge at page x [x] and its
     * baseline at page y [baselineY]. Main thread only, after [isReady].
     * Paints through the TeXIcon/AndroidGraphics2D layer directly onto the
     * Canvas (no bitmap cache), so the existing view transform (zoom/pan)
     * applies to the formula just like to any other page-space drawing.
     */
    fun draw(canvas: Canvas, layout: MathLayout, x: Float, baselineY: Float) {
        val icon = layout.icon ?: return
        val insets = layout.insets
        val g2 = AndroidGraphics2D().apply { setCanvas(canvas) }
        val left = insets?.left ?: 0
        val top = insets?.top ?: 0
        // paintIcon(x, y) places the formula's left edge at x + insets.left and
        // its baseline at y + insets.top + height (page units), so back the
        // insets out to hit the requested position exactly.
        icon.paintIcon(
            null,
            g2,
            (x - left).toInt(),
            (baselineY - top - layout.height).toInt()
        )
    }
}

/** Typeset math size in page units (14 pt). */
const val MATH_SIZE_PT: Float = 14f
