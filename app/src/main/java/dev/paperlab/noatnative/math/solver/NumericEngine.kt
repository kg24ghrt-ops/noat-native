package dev.paperlab.noatnative.math.solver

import java.util.Locale
import org.apache.commons.math3.analysis.solvers.BrentSolver
import org.apache.commons.math3.analysis.solvers.LaguerreSolver

/**
 * Bridge to Apache Commons Math 3 (org.apache.commons:commons-math3) — the
 * packaged Java math engine. Used for what exact rational arithmetic cannot do:
 *
 * - [solvePolynomialAll]: roots of polynomial equations of ANY degree (Laguerre's method).
 * - [findRoots]: real roots of f(x) = 0 that is not a polynomial (Brent's method with bracket
 *   scanning), e.g. cos(x) = x, x^x = 10, e^x = x^2.
 * - [evaluateAt]: numeric value of the AST at one point (used by the paths above).
 *
 * Exact rational arithmetic stays the fast path for linear/quadratic equations and for pure
 * rational arithmetic steps; this class is the wide-spectrum net underneath.
 */
object NumericEngine {

    /** Evaluates [e] with [variable] bound to [x]. Unbound other symbols are an error. */
    fun evaluateAt(e: Expr, variable: String, x: Double): Double = eval(e, mapOf(variable to x))

    private fun eval(e: Expr, env: Map<String, Double>): Double = when (e) {
        is Expr.Num -> e.value.toDouble()
        is Expr.Const -> if (e.kind == ConstKind.PI) Math.PI else Math.E
        is Expr.Symbol -> env[e.name] ?: throw ArithmeticException("unbound symbol ${e.name}")
        is Expr.Add -> eval(e.left, env) + eval(e.right, env)
        is Expr.Sub -> eval(e.left, env) - eval(e.right, env)
        is Expr.Mul -> eval(e.left, env) * eval(e.right, env)
        is Expr.Div -> eval(e.left, env) / eval(e.right, env)
        is Expr.Neg -> -eval(e.inner, env)
        is Expr.Pow -> Math.pow(eval(e.base, env), eval(e.exp, env))
        is Expr.Sqrt -> Math.pow(eval(e.inner, env), 1.0 / e.index)
        is Expr.Func -> when (e.name) {
            "sin" -> Math.sin(eval(e.arg, env))
            "cos" -> Math.cos(eval(e.arg, env))
            "tan" -> Math.tan(eval(e.arg, env))
            "ln" -> Math.log(eval(e.arg, env))
            "log" -> Math.log10(eval(e.arg, env))
            "exp" -> Math.exp(eval(e.arg, env))
            else -> throw ArithmeticException("unknown function ${e.name}")
        }
        is Expr.Abs -> Math.abs(eval(e.inner, env))
    }

    /**
     * All roots of the polynomial with ascending-order [coeffs], including complex ones,
     * via Laguerre's method. Returns (real, imaginary) pairs. Never throws; on failure
     * returns an empty list.
     */
    fun solvePolynomialAll(coeffs: List<Rational>): List<Pair<Double, Double>> {
        if (coeffs.size < 2) return emptyList()
        return try {
            val solver = LaguerreSolver(1e-12, 1e-12)
            val coef = coeffs.map { it.toDouble() }.toDoubleArray()
            // The default unlimited-evaluation Laguerre can spin without converging on
            // degenerate guesses; try a few bounded guesses instead.
            val roots = listOf(0.0, 1.0, -1.0, 2.0).firstNotNullOfOrNull { guess ->
                try {
                    solver.solveAllComplex(coef, guess, 2000)
                } catch (e: Exception) {
                    null
                }
            }
            roots?.map { it.real to it.imaginary } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Real roots of f(x) = 0 inside [[lo], [hi]]: sign-change bracketing on a uniform grid,
     * each bracket refined by Brent's method. Near-miss zeroes on grid points count. Even-
     * multiplicity roots that never change sign are not detected. Never throws.
     */
    fun findRoots(f: (Double) -> Double, lo: Double = -100.0, hi: Double = 100.0, samples: Int = 2000): List<Double> {
        val solver = BrentSolver(1e-12, 1e-12)
        val roots = mutableListOf<Double>()
        fun add(r: Double) {
            if (r.isNaN() || r.isInfinite()) return
            if (roots.none { kotlin.math.abs(it - r) < 1e-7 }) roots.add(r)
        }
        var prevX = lo
        var prevY = safe(f, prevX)
        for (i in 1..samples) {
            val x = lo + (hi - lo) * i / samples
            val y = safe(f, x)
            if (y == 0.0) add(x)
            else if (!prevY.isNaN() && !y.isNaN() && prevY * y < 0 && prevY.isFinite() && y.isFinite()) {
                // Brackets touching a (non-finite) pole are dropped before refining:
                // the sign change is the pole, not a root.
                val bracketScale = kotlin.math.max(1.0, maxOf(kotlin.math.abs(prevY), kotlin.math.abs(y)))
                try {
                    val r = solver.solve(500, { t: Double -> f(t) }, prevX, x)
                    // Reject pole crossings: a genuine root has |f(r)| tiny relative to
                    // the bracket endpoints; a pole crossing "converges" onto the pole
                    // with |f(r)| still huge.
                    val residual = kotlin.math.abs(safe(f, r))
                    if (residual <= 1e-6 * bracketScale) add(r)
                } catch (_: Exception) {
                    // No convergence in this bracket; skip.
                }
            }
            // Exact endpoint zero: catch at i == samples
            prevX = x; prevY = y
        }
        return roots.sorted()
    }

    private fun safe(f: (Double) -> Double, x: Double): Double = try {
        f(x)
    } catch (_: Exception) {
        Double.NaN
    }

    /** Formats [v] as a trimmed decimal, snapping values within 1e-9 of an integer to the integer. */
    fun trimDouble(v: Double): String {
        if (v.isNaN()) return "NaN"
        if (v.isInfinite()) return if (v > 0) "\\infty" else "-\\infty"
        val r = Math.rint(v)
        if (kotlin.math.abs(v - r) < 1e-9 * kotlin.math.max(1.0, kotlin.math.abs(v)) && kotlin.math.abs(v) < 1e15) {
            return r.toLong().toString()
        }
        return String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
    }

    /** LaTeX for a root expressed as a + bi / a - bi from (real, imaginary) parts. */
    fun complexLatex(variable: String, real: Double, imag: Double): String {
        val r = trimDouble(real)
        val b = trimDouble(kotlin.math.abs(imag))
        val imagBody = if (b == "1") "i" else "${b}i"
        return when {
            kotlin.math.abs(imag) < 1e-9 -> trimDouble(real)
            kotlin.math.abs(real) < 1e-9 -> if (imag < 0) "-$imagBody" else imagBody
            imag < 0 -> "$r - $imagBody"
            else -> "$r + $imagBody"
        }
    }
}
