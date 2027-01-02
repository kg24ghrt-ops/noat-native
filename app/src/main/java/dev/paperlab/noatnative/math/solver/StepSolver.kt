package dev.paperlab.noatnative.math.solver

/** What the solver was asked to do. */
enum class Kind {
    /** No variables: step-by-step numeric evaluation. */
    EVALUATE,
    /** Variables present, no '=': symbolic simplification (like-term combining). */
    SIMPLIFY,
    /** \frac{d}{dx} / leading d/dx input: symbolic differentiation + simplification. */
    DIFFERENTIATE,
    /** One unknown, '=' with degree 1. */
    SOLVE_LINEAR,
    /** One unknown, '=' with degree 2. */
    SOLVE_QUADRATIC,
    /** One unknown, polynomial of any degree ≥ 3 (Laguerre's method). */
    SOLVE_POLYNOMIAL,
    /** One unknown, non-polynomial equation (Brent's method). */
    SOLVE_NUMERIC,
    /** Unsupported or unparseable input; see [Solution.message]. */
    UNSUPPORTED
}

/** One worked step: a plain-English description plus its LaTeX. */
data class Step(val description: String, val latex: String)

/** Outcome of [StepSolver.solve]. Never throws. */
data class Solution(
    val kind: Kind,
    val steps: List<Step>,
    /** jlatexmath-compatible LaTeX of the final answer ("" when UNSUPPORTED). */
    val resultLatex: String,
    /** Human-readable failure/summary, may be "". */
    val message: String
)

/**
 * Public entry point: parses the LaTeX source of a MATH item and works it out,
 * step by step, fully offline. Never throws — unparseable or out-of-scope input
 * yields [Solution.Kind.UNSUPPORTED] with a message.
 */
object StepSolver {

    private val DERIV_LATEX = Regex("""^\\[dtc]?frac\s*\{d\}\s*\{\s*d\s*([a-zA-Z])\s*\}""")
    private val DERIV_SLASH = Regex("""^d\s*/\s*d([a-zA-Z])""")

    fun solve(latex: String): Solution {
        val input = latex.trim()
        if (input.isEmpty()) {
            return Solution(Kind.UNSUPPORTED, emptyList(), "", "Nothing to solve: the formula is empty.")
        }
        try {
            // Derivative request?
            val derivMatch = DERIV_LATEX.find(input) ?: DERIV_SLASH.find(input)
            if (derivMatch != null) {
                val variable = derivMatch.groupValues[1]
                val body = input.substring(derivMatch.range.last + 1).trim()
                return differentiate(body, variable)
            }
            when (LatexParser.countTopLevelEquals(input)) {
                0 -> return evaluateOrSimplify(input)
                1 -> {
                    val (lhsRaw, rhsRaw) = LatexParser.splitAtTopLevelEquals(input)
                        ?: return Solution(Kind.UNSUPPORTED, emptyList(), "", "Could not split the equation at '='.")
                    val lhs = parse(lhsRaw) ?: return parseFailure()
                    val rhs = parse(rhsRaw) ?: return parseFailure()
                    val symbols = freeSymbols(lhs) + freeSymbols(rhs)
                    if (symbols.isEmpty()) return numbersOnlyEquation(lhs, rhs)
                    if (symbols.size != 1) {
                        return Solution(
                            Kind.UNSUPPORTED, emptyList(), "",
                            "Expected exactly one unknown, found ${symbols.sorted().joinToString(", ")}."
                        )
                    }
                    return Solve.solveEquation(lhs, rhs, symbols.first())
                }
                else -> return Solution(Kind.UNSUPPORTED, emptyList(), "", "Equations with more than one '=' are not supported.")
            }
        } catch (e: ArithmeticException) {
            return Solution(Kind.UNSUPPORTED, emptyList(), "", "The expression cannot be evaluated exactly (division by zero or unsupported operation).")
        } catch (e: Exception) {
            return Solution(Kind.UNSUPPORTED, emptyList(), "", e.message ?: "Unsupported input.")
        }
    }

    private var lastParseError: String = ""

    private fun parse(s: String): Expr? = try {
        LatexParser.parseExpression(s)
    } catch (e: ParseException) {
        lastParseError = e.message ?: "unparseable LaTeX"
        null
    } catch (e: Exception) {
        lastParseError = e.message ?: "unexpected parser error"
        null
    }

    private fun parseFailure() =
        Solution(Kind.UNSUPPORTED, emptyList(), "", "Invalid formula: ${lastParseError.ifEmpty { "the expression could not be parsed." }}")

    // ---------- differentiate ----------

    private fun differentiate(body: String, variable: String): Solution {
        val e = parse(body)
            ?: return Solution(Kind.UNSUPPORTED, emptyList(), "", "Invalid formula to differentiate: ${lastParseError.ifEmpty { "the function could not be parsed." }}")
        // Other symbols are treated as constants (standard convention); d/dx(y) = 0.
        return try {
            val (raw, ruleSteps) = Differentiate.derivative(e, variable)
            val simplified = Simplify.combineLikeTerms(raw)
            val steps = ruleSteps.toMutableList()
            steps += Step("Simplify the derivative", exprLatex(simplified))
            Solution(Kind.DIFFERENTIATE, steps, exprLatex(simplified), "")
        } catch (e: UnsupportedOperationException) {
            Solution(Kind.UNSUPPORTED, emptyList(), "", e.message ?: "This derivative is not supported.")
        }
    }

    // ---------- evaluate / simplify ----------

    private fun evaluateOrSimplify(input: String): Solution {
        val e = parse(input) ?: return parseFailure()
        return if (hasNoFreeSymbols(e)) {
            evaluate(e)
        } else {
            simplifySteps(e, Simplify.combineLikeTerms(e))
        }
    }

    /** Both sides of an equation are pure numbers: report whether it holds. */
    private fun numbersOnlyEquation(lhs: Expr, rhs: Expr): Solution {
        val steps = mutableListOf<Step>()
        return try {
            if (containsNonRational(lhs) || containsNonRational(rhs)) {
                val l = approx(lhs); val r = approx(rhs)
                val holds = kotlin.math.abs(l - r) < 1e-9
                return Solution(
                    Kind.EVALUATE,
                    listOf(Step("Evaluate both sides numerically", "${trimDecimal(l)} \\stackrel{?}{=} ${trimDecimal(r)}")),
                    "${trimDecimal(l)} = ${trimDecimal(r)}",
                    if (holds) "Both sides are equal; the equation holds." else "The two sides differ; the equation does not hold."
                )
            }
            val l = evalExact(lhs, steps)
            val r = evalExact(rhs, steps)
            val holds = l == r
            steps += Step(
                if (holds) "Both sides evaluate to the same number" else "The two sides evaluate to different numbers",
                "${l.toLatex()} = ${r.toLatex()}"
            )
            Solution(
                Kind.EVALUATE, steps, "${l.toLatex()} = ${r.toLatex()}",
                if (holds) "Both sides are equal; the equation holds." else "The two sides differ; the equation does not hold."
            )
        } catch (e: ArithmeticException) {
            Solution(Kind.UNSUPPORTED, emptyList(), "", "Division by zero.")
        }
    }

    private fun simplifySteps(original: Expr, simplified: Expr): Solution {
        val steps = mutableListOf<Step>()
        val terms = Simplify.collectTerms(Simplify.simplify(original))
        // Group terms by like factor to describe what was combined.
        val groups = LinkedHashMap<String, MutableList<Expr>>()
        for (t in terms) {
            val key = Simplify.termKey(t.rest)
            groups.getOrPut(key) { mutableListOf() } += if (t.coeff.isOne) {
                t.rest ?: Expr.ONE
            } else {
                Expr.Mul(Expr.Num(t.coeff), t.rest ?: Expr.ONE)
            }
        }
        var combinedAny = false
        for ((key, bucket) in groups) {
            if (bucket.size > 1) {
                combinedAny = true
                val sum = bucket.reduce { a, b -> Expr.Add(a, b) }
                val combined = Simplify.combineLikeTerms(sum)
                steps += Step(
                    "Combine like terms: ${bucket.joinToString(" + ") { exprLatex(it) }}",
                    exprLatex(combined)
                )
            }
        }
        if (!combinedAny) {
            val folded = Simplify.simplify(original)
            if (folded != original) {
                steps += Step("Fold constants and apply identities", exprLatex(folded))
            } else {
                steps += Step("The expression is already in simplest form", exprLatex(simplified))
            }
        }
        if (exprLatex(simplified) != exprLatex(original)) {
            steps += Step("Write the simplified result", exprLatex(simplified))
        }
        return Solution(Kind.SIMPLIFY, steps, exprLatex(simplified), "")
    }

    private fun evaluate(e: Expr): Solution {
        if (containsNonRational(e)) {
            // π, e or transcendental functions: evaluate approximately.
            return approximate(e)
        }
        val steps = mutableListOf<Step>()
        return try {
            val result = evalExact(e, steps)
            if (steps.isEmpty()) {
                steps += Step("The value is already known", result.toLatex())
            }
            Solution(Kind.EVALUATE, steps, result.toLatex(), "")
        } catch (ex: ArithmeticException) {
            if (ex.message == "division by zero") {
                Solution(Kind.UNSUPPORTED, emptyList(), "", "Division by zero.")
            } else {
                // Not exactly computable (irrational roots, fractional powers):
                // fall back to approximate evaluation instead of failing outright.
                approximate(e)
            }
        }
    }

    private fun approximate(e: Expr): Solution {
        return try {
            val value = approx(e)
            if (value.isNaN() || value.isInfinite()) {
                Solution(Kind.UNSUPPORTED, emptyList(), "", "The expression evaluates to an undefined value.")
            } else {
                Solution(Kind.EVALUATE, listOf(Step("Evaluate numerically", "\\approx ${trimDecimal(value)}")), "\\approx ${trimDecimal(value)}", "")
            }
        } catch (ex: Exception) {
            Solution(Kind.UNSUPPORTED, emptyList(), "", "Could not evaluate this expression.")
        }
    }

    private fun containsNonRational(e: Expr): Boolean = when (e) {
        is Expr.Const, is Expr.Func -> true
        is Expr.Num, is Expr.Symbol -> false
        is Expr.Add -> containsNonRational(e.left) || containsNonRational(e.right)
        is Expr.Sub -> containsNonRational(e.left) || containsNonRational(e.right)
        is Expr.Mul -> containsNonRational(e.left) || containsNonRational(e.right)
        is Expr.Div -> containsNonRational(e.left) || containsNonRational(e.right)
        is Expr.Neg -> containsNonRational(e.inner)
        is Expr.Pow -> containsNonRational(e.base) || containsNonRational(e.exp)
        is Expr.Sqrt -> containsNonRational(e.inner)
        is Expr.Abs -> containsNonRational(e.inner)
    }

    /** Exact rational evaluation with a step per operation, innermost first. */
    private fun evalExact(e: Expr, steps: MutableList<Step>): Rational = when (e) {
        is Expr.Num -> e.value
        is Expr.Neg -> evalExact(e.inner, steps).negate()
        is Expr.Add -> binStep(e.left, e.right, "+", steps) { a, b -> a + b }
        is Expr.Sub -> binStep(e.left, e.right, "-", steps) { a, b -> a - b }
        is Expr.Mul -> binStep(e.left, e.right, "\\cdot", steps) { a, b -> a * b }
        is Expr.Div -> binStep(e.left, e.right, "/", steps) { a, b -> a / b }
        is Expr.Pow -> {
            val base = evalExact(e.base, steps)
            val expExpr = e.exp
            if (expExpr is Expr.Num && expExpr.value.isInteger) {
                val n = expExpr.value.toBigIntegerOrNull()!!
                val value = if (n.signum() >= 0) {
                    var acc = Rational.ONE
                    repeat(n.toInt()) { acc *= base }
                    acc
                } else {
                    var acc = Rational.ONE
                    repeat(n.negate().toInt()) { acc *= base }
                    Rational.ONE / acc
                }
                steps += Step("Evaluate the power", "${exprLatex(e.base)}^{${exprLatex(e.exp)}} = ${value.toLatex()}")
                value
            } else {
                throw ArithmeticException("non-integer exponent")
            }
        }
        is Expr.Sqrt -> {
            val inner = evalExact(e.inner, steps)
            val value = Rational.nthRootIfPerfectPower(inner, e.index)
                ?: throw ArithmeticException("not a perfect ${e.index}th power")
            val rootLatex = if (e.index == 2) "\\sqrt{${exprLatex(e.inner)}}" else "\\sqrt[${e.index}]{${exprLatex(e.inner)}}"
            steps += Step("Evaluate the root", "$rootLatex = ${value.toLatex()}")
            value
        }
        is Expr.Abs -> evalExact(e.inner, steps).abs()
        else -> throw ArithmeticException("not evaluable exactly")
    }

    private val READABLE_OP = mapOf("+" to "add", "-" to "subtract", "\\cdot" to "multiply", "/" to "divide")

    private fun binStep(l: Expr, r: Expr, op: String, steps: MutableList<Step>, f: (Rational, Rational) -> Rational): Rational {
        val lv = evalExact(l, steps)
        val rv = evalExact(r, steps)
        val value = f(lv, rv)
        val verb = READABLE_OP[op] ?: "compute"
        steps += Step("${verb.replaceFirstChar { it.uppercase() }}: ${lv.toLatex()} $op ${rv.toLatex()}", "${lv.toLatex()} $op ${rv.toLatex()} = ${value.toLatex()}")
        return value
    }

    private fun approx(e: Expr): Double = when (e) {
        is Expr.Num -> e.value.toDouble()
        is Expr.Const -> if (e.kind == ConstKind.PI) Math.PI else Math.E
        is Expr.Symbol -> throw ArithmeticException("unbound symbol ${e.name}")
        is Expr.Add -> approx(e.left) + approx(e.right)
        is Expr.Sub -> approx(e.left) - approx(e.right)
        is Expr.Mul -> approx(e.left) * approx(e.right)
        is Expr.Div -> approx(e.left) / approx(e.right)
        is Expr.Neg -> -approx(e.inner)
        is Expr.Pow -> Math.pow(approx(e.base), approx(e.exp))
        is Expr.Sqrt -> Math.pow(approx(e.inner), 1.0 / e.index)
        is Expr.Func -> when (e.name) {
            "sin" -> Math.sin(approx(e.arg))
            "cos" -> Math.cos(approx(e.arg))
            "tan" -> Math.tan(approx(e.arg))
            "ln" -> Math.log(approx(e.arg))
            "log" -> Math.log10(approx(e.arg))
            "exp" -> Math.exp(approx(e.arg))
            else -> throw ArithmeticException("unknown function ${e.name}")
        }
        is Expr.Abs -> Math.abs(approx(e.inner))
    }

    private fun trimDecimal(v: Double): String {
        val s = String.format(java.util.Locale.US, "%.6f", v)
        return s.trimEnd('0').trimEnd('.')
    }
}
