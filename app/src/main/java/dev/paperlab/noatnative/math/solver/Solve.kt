package dev.paperlab.noatnative.math.solver
/** Linear and quadratic equation solving with exact-rational steps. */
object Solve {
    /** Splits n = s^2 * m with m square-free (n >= 0). */
    private fun splitSquare(n: java.math.BigInteger): Pair<java.math.BigInteger, java.math.BigInteger> {
        var m = n.abs()
        var s = java.math.BigInteger.ONE
        var i = java.math.BigInteger.TWO
        while (i.multiply(i) <= m) {
            val i2 = i.multiply(i)
            while (m.mod(i2).signum() == 0) {
                m = m.divide(i2)
                s = s.multiply(i)
            }
            i = i.add(java.math.BigInteger.ONE)
        }
        return s to m
    }
    /** LaTeX for \frac{sqrt(value)}{twoA} with the radical simplified (sqrt(v) = s*sqrt(m)/den). */
    private fun radicalLatex(value: Rational, twoA: Rational): String {
        val t = value.num * value.den
        val (s, m) = splitSquare(t)
        if (m == java.math.BigInteger.ONE) return (Rational.of(s) / (Rational.of(value.den) * twoA)).toLatex()
        val coeff = Rational.of(s) / (Rational.of(value.den) * twoA)
        val body = "\\sqrt{$m}"
        return when {
            coeff.isOne -> body
            coeff.isInteger -> "${coeff.toLatex()}$body"
            coeff.num.abs() == java.math.BigInteger.ONE -> "\\frac{$body}{${coeff.den}}"
            else -> "\\frac{${coeff.num.abs()}$body}{${coeff.den}}"
        }
    }
    /** Builds the equation steps and the result. [lhsLatex]/[rhsLatex] are the raw side prints. */
    fun solveEquation(lhs: Expr, rhs: Expr, variable: String): Solution {
        val steps = mutableListOf<Step>()
        val moved = Simplify.simplify(Expr.Sub(lhs, rhs))
        // Step 1: bring everything to one side
        steps += Step(
            "Move all terms to one side of the equation",
            "${exprLatex(moved)} = 0"
        )
        val combined = Simplify.combineLikeTerms(moved)
        val coeffs = Simplify.toPolynomial(combined, variable)
        if (coeffs == null) {
            // Non-polynomial equation (trig, exponentials, ...): solve f(x) = lhs - rhs numerically.
            return solveNumeric(combined, variable, steps)
        }
        val trimmed = coeffs.dropLastWhile { it.isZero }
        val degree = trimmed.size - 1
        when (degree) {
            -1 -> {
                steps += Step("The equation reduces to 0 = 0", "0 = 0")
                steps += Step("Conclusion: every value works", "x \\in \\mathbb{R}")
                return Solution(Kind.SOLVE_LINEAR, steps, "\\text{infinitely many solutions}", "The equation is an identity: every value of $variable satisfies it.")
            }
            0 -> {
                steps += Step("The variable cancels out and a non-zero constant remains", "${trimmed[0].toLatex()} = 0")
                return Solution(Kind.SOLVE_LINEAR, steps, "\\text{no solution}", "The equation is impossible (contradiction); there is no solution.")
            }
            1 -> {
                val (parts) = solveLinearExact(trimmed[1], trimmed[0], variable, steps)
                return Solution(Kind.SOLVE_LINEAR, steps, parts.joinToString(", "), "")
            }
            2 -> {
                val (parts) = solveQuadraticExact(trimmed[2], trimmed[1], trimmed[0], variable, steps)
                return Solution(Kind.SOLVE_QUADRATIC, steps, parts.joinToString(", "), "")
            }
            else -> return solvePolynomialGeneral(trimmed, variable, steps)
        }
    }

    /** Exact rational linear solve; [steps] gets the same worked steps as the direct path. */
    private fun solveLinearExact(a: Rational, c: Rational, variable: String, steps: MutableList<Step>): Triple<List<String>, Int, Int> {
        steps += Step(
            "Identify the linear form a${variable} + b = 0 with a = ${a.toLatex()}, b = ${c.toLatex()}",
            "${a.toLatex()}${variable} + (${c.toLatex()}) = 0"
        )
        val negB = c.negate()
        steps += Step(
            "Isolate ${variable}: subtract b from both sides",
            "${a.toLatex()}${variable} = ${negB.toLatex()}"
        )
        val x = negB / a
        steps += Step(
            "Divide both sides by the coefficient of ${variable}",
            "${variable} = \\frac{${negB.toLatex()}}{${a.toLatex()}}${if (x.isInteger) " = ${x.toLatex()}" else ""}"
        )
        if (!x.isInteger) {
            steps += Step("Reduce the fraction to lowest terms", "${variable} = ${x.toLatex()}")
        }
        return Triple(listOf("$variable = ${x.toLatex()}"), 1, 0)
    }

    /** Exact rational quadratic solve; [steps] gets the same worked steps as the direct path. */
    private fun solveQuadraticExact(a: Rational, b: Rational, c: Rational, variable: String, steps: MutableList<Step>): Triple<List<String>, Int, Int> {
        steps += Step(
            "Identify a = ${a.toLatex()}, b = ${b.toLatex()}, c = ${c.toLatex()} in a${variable}^{2} + b${variable} + c = 0",
            "a = ${a.toLatex()}, \\quad b = ${b.toLatex()}, \\quad c = ${c.toLatex()}"
        )
        val disc = b * b - Rational.of(4) * a * c
        steps += Step(
            "Compute the discriminant \\Delta = b^2 - 4ac",
            "\\Delta = (${b.toLatex()})^{2} - 4 \\cdot ${a.toLatex()} \\cdot ${c.toLatex()} = ${disc.toLatex()}"
        )
        val twoA = a * Rational.of(2)
        val negB = b.negate()
        return when {
            disc.signum < 0 -> {
                steps += Step(
                    "\\Delta < 0, so there is one complex conjugate pair of roots",
                    "${variable} = \\frac{-b \\pm i\\sqrt{-\\Delta}}{2a}"
                )
                val negDiscSqrt = Simplify.sqrtOrNull(disc.negate())
                val real = negB / twoA
                val realLatex = real.toLatex()
                val imagTerm = if (negDiscSqrt != null) {
                    val ratio = negDiscSqrt / twoA
                    "\\frac{${negDiscSqrt.toLatex()}}{${twoA.toLatex()}} i".let { if (ratio.isOne) "i" else if (ratio.isInteger) "${ratio.toLatex()} i" else it }
                } else {
                    "${radicalLatex(disc.negate(), twoA)} i"
                }
                val result = if (real.isZero) "$variable = \\pm $imagTerm" else "$variable = $realLatex \\pm $imagTerm"
                steps += Step(
                    "Substitute a, b, \\Delta into the quadratic formula",
                    result
                )
                Triple(listOf(result), 0, 2)
            }
            disc.isZero -> {
                val x = negB / twoA
                steps += Step(
                    "\\Delta = 0, so there is exactly one (repeated) real root",
                    "${variable} = \\frac{-b}{2a} = \\frac{${negB.toLatex()}}{${twoA.toLatex()}}"
                )
                steps += Step("Evaluate the quotient", "${variable} = ${x.toLatex()}")
                Triple(listOf("$variable = ${x.toLatex()}"), 2, 0)
            }
            else -> {
                val perfect = Simplify.sqrtOrNull(disc)
                steps += Step(
                    "\\Delta > 0, so there are two distinct real roots",
                    "${variable} = \\frac{-b \\pm \\sqrt{\\Delta}}{2a}"
                )
                if (perfect != null) {
                    steps += Step(
                        "\\sqrt{\\Delta} = \\sqrt{${disc.toLatex()}} = ${perfect.toLatex()}",
                        "${variable} = \\frac{${negB.toLatex()} \\pm ${perfect.toLatex()}}{${twoA.toLatex()}}"
                    )
                    val x1 = (negB + perfect) / twoA
                    val x2 = (negB - perfect) / twoA
                    steps += Step(
                        "Evaluate both roots",
                        "${variable}_{1} = ${x1.toLatex()}, \\quad ${variable}_{2} = ${x2.toLatex()}"
                    )
                    Triple(listOf("$variable = ${x1.toLatex()}", "$variable = ${x2.toLatex()}"), 2, 0)
                } else {
                    steps += Step(
                        "\\sqrt{\\Delta} = \\sqrt{${disc.toLatex()}}",
                        "${variable} = \\frac{${negB.toLatex()} \\pm \\sqrt{${disc.toLatex()}}}{${twoA.toLatex()}}"
                    )
                    val realPart = negB / twoA
                    val radLatex = radicalLatex(disc, twoA)
                    val result = if (realPart.isZero) "$variable = \\pm $radLatex" else "$variable = ${realPart.toLatex()} \\pm $radLatex"
                    steps += Step("Split the fraction", result)
                    Triple(listOf(result), 2, 0)
                }
            }
        }
    }

    /** Polynomial equations of any degree: exact-rational pre-processing (x^k factoring and the
     * rational-root theorem), then the exact low-degree path (≤ 2) or the numerical solver
     * (Laguerre) only on what remains. */
    private fun solvePolynomialGeneral(trimmed: List<Rational>, variable: String, steps: MutableList<Step>): Solution {
        val degree = trimmed.size - 1
        val poly = buildPolynomialExpr(trimmed, variable)
        steps += Step(
            "Expand and combine like terms",
            "${exprLatex(poly)} = 0"
        )
        // (a) factor out x^k for zero low-order coefficients — root 0 with multiplicity k
        val (zeroPower, withoutZero) = PolynomialRoots.factorXPowers(trimmed)
        if (zeroPower > 0) {
            steps += Step(
                "Factor out ${variable}^{$zeroPower}",
                "${variable} = 0${if (zeroPower > 1) " \\;\\text{(multiplicity $zeroPower)}" else ""} \\;\\text{is a root}"
            )
        }
        // (b) exact rational roots with the rational-root theorem, deflating as we go
        val rationalRoots = PolynomialRoots.rationalRoots(withoutZero)
        var remaining = rationalRoots.fold(withoutZero) { acc, (r, m) -> PolynomialRoots.deflate(acc, r, m) }
        for ((r, m) in rationalRoots) {
            steps += Step(
                "Try a rational root of the factors of the constant and leading coefficients: $variable = ${r.toLatex()} works",
                "$variable = ${r.toLatex()}${if (m > 1) " \\;\\text{is a root (multiplicity $m)}" else " \\;\\text{is a root}"}"
            )
        }
        val parts = mutableListOf<String>()
        fun part(root: Pair<Double, Double>, mult: Int): String {
            val suffix = if (mult > 1) " \\;\\text{(multiplicity $mult)}" else ""
            return "$variable = ${NumericEngine.complexLatex(variable, root.first, root.second)}$suffix"
        }
        if (zeroPower > 0) {
            parts += "$variable = 0${if (zeroPower > 1) " \\;\\text{(multiplicity $zeroPower)}" else ""}"
        }
        for ((r, m) in rationalRoots) {
            parts += "$variable = ${r.toLatex()}${if (m > 1) " \\;\\text{(multiplicity $m)}" else ""}"
        }
        var realRootsCount = (if (zeroPower > 0) zeroPower else 0) + rationalRoots.sumOf { it.second }
        var complexRootsCount = 0
        // (c) solve what remains: exact for degree ≤ 2, numerical solver otherwise
        val remainingDegree = remaining.size - 1
        if (remainingDegree == 1) {
            steps += Step(
                "Solve the remaining linear equation exactly",
                "${exprLatex(buildPolynomialExpr(remaining, variable))} = 0"
            )
            val (extra, extraReal, extraComplex) = solveLinearExact(remaining[1], remaining[0], variable, steps)
            parts += extra
            realRootsCount += extraReal; complexRootsCount += extraComplex
        } else if (remainingDegree == 2) {
            steps += Step(
                "Solve the remaining quadratic equation exactly",
                "${exprLatex(buildPolynomialExpr(remaining, variable))} = 0"
            )
            val (extra, extraReal, extraComplex) = solveQuadraticExact(remaining[2], remaining[1], remaining[0], variable, steps)
            parts += extra
            realRootsCount += extraReal; complexRootsCount += extraComplex
        } else if (remainingDegree >= 3) {
            steps += Step(
                "Find all roots with a numerical solver",
                "${exprLatex(buildPolynomialExpr(remaining, variable))} = 0"
            )
            val grouped = PolynomialRoots.groupMultiplicity(
                PolynomialRoots.snap(PolynomialRoots.newtonPolish(remaining, NumericEngine.solvePolynomialAll(remaining)))
            )
            for ((root, m) in grouped) {
                parts += part(root, m)
            }
            realRootsCount += grouped.filter { it.first.second == 0.0 }.sumOf { it.second }
            complexRootsCount += grouped.filter { it.first.second != 0.0 }.sumOf { it.second }
        }
        val rootsLatex = parts.joinToString(", ")
        steps += Step(
            "The solver returns ${parts.size} distinct roots ($realRootsCount real, $complexRootsCount complex)",
            rootsLatex
        )
        if (parts.isEmpty()) {
            return Solution(Kind.UNSUPPORTED, emptyList(), "", "Could not solve this polynomial equation.")
        }
        return Solution(Kind.SOLVE_POLYNOMIAL, steps, rootsLatex, "")
    }

    /** f(x) = 0 with a transcendental f: Brent's method with bracket scanning. */
    private fun solveNumeric(combined: Expr, variable: String, steps: MutableList<Step>): Solution {
        steps += Step(
            "Not a polynomial in $variable; move everything to one side",
            "f($variable) = ${exprLatex(combined)} = 0"
        )
        steps += Step(
            "Solve numerically by scanning for sign changes and refining",
            "f($variable) = 0"
        )
        val f: (Double) -> Double = { x -> NumericEngine.evaluateAt(combined, variable, x) }
        val roots = NumericEngine.findRoots(f)
        if (roots.isEmpty()) {
            return Solution(
                Kind.UNSUPPORTED, emptyList(), "",
                "No real roots of f(x) = 0 found in [-100, 100]. Try a different equation or check the formula."
            )
        }
        for (r in roots) {
            val residual = try {
                NumericEngine.evaluateAt(combined, variable, r)
            } catch (e: Exception) {
                Double.NaN
            }
            steps += Step(
                "Refine the bracket: ${variable} ≈ ${NumericEngine.trimDouble(r)} (residual ≈ ${NumericEngine.trimDouble(residual)})",
                "$variable \\approx ${NumericEngine.trimDouble(r)}"
            )
        }
        val resultLatex = roots.joinToString(", ") { r -> "$variable \\approx ${NumericEngine.trimDouble(r)}" }
        return Solution(Kind.SOLVE_NUMERIC, steps, resultLatex, "")
    }

    /** Builds the ascending polynomial as an Expr (negative coefficients become Sub/Neg). */
    private fun buildPolynomialExpr(trimmed: List<Rational>, variable: String): Expr {
        var acc: Expr? = null
        for (i in trimmed.indices.reversed()) {
            val c = trimmed[i]
            if (c.isZero) continue
            val absC = c.abs()
            val term: Expr = when (i) {
                0 -> Expr.Num(absC)
                1 -> {
                    val rest: Expr = Expr.Symbol(variable)
                    if (absC.isOne) rest else Expr.Mul(Expr.Num(absC), rest)
                }
                else -> {
                    val rest: Expr = Expr.Pow(Expr.Symbol(variable), Expr.Num(Rational.of(i.toLong())))
                    if (absC.isOne) rest else Expr.Mul(Expr.Num(absC), rest)
                }
            }
            acc = when (acc) {
                null -> if (c.signum < 0) Expr.Neg(term) else term
                else -> if (c.signum < 0) Expr.Sub(acc, term) else Expr.Add(acc, term)
            }
        }
        return acc ?: Expr.ZERO
    }
}
