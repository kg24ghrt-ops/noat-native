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

            ?: return Solution(

                Kind.UNSUPPORTED,

                emptyList(),

                "",

                "Only polynomial equations in one unknown are supported (linear and quadratic)."

            )

        val trimmed = coeffs.dropLastWhile { it.isZero }

        val degree = trimmed.size - 1

        when (degree) {

            -1 -> {

                steps += Step("The equation reduces to 0 = 0", "0 = 0")

                steps += Step("Conclusion: every value works", "x \\in \\mathbb{R}")

                return Solution(Kind.SOLVE_LINEAR, steps, "infinitely many solutions", "The equation is an identity: every value of $variable satisfies it.")

            }

            0 -> {

                steps += Step("The variable cancels out and a non-zero constant remains", "${trimmed[0].toLatex()} = 0")

                return Solution(Kind.SOLVE_LINEAR, steps, "no solution", "The equation is impossible (contradiction); there is no solution.")

            }

            1 -> {

                val a = trimmed[1]; val c = trimmed[0]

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

                    "${variable} = \\frac{${negB.toLatex()}}{${a.toLatex()}}"

                )

                if (!x.isInteger) {

                    steps += Step("Reduce the fraction to lowest terms", "${variable} = ${x.toLatex()}")

                }

                return Solution(Kind.SOLVE_LINEAR, steps, "${variable} = ${x.toLatex()}", "")

            }

            2 -> {

                val a = trimmed[2]; val b = trimmed[1]; val c = trimmed[0]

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

                when {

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

                            "\\frac{\\sqrt{${disc.negate().toLatex()}}}{${twoA.toLatex()}} i"

                        }

                        val result = if (real.isZero) "$variable = \\pm $imagTerm" else "$variable = $realLatex \\pm $imagTerm"
                        steps += Step(

                            "Substitute a, b, \\Delta into the quadratic formula",

                            result

                        )

                        return Solution(Kind.SOLVE_QUADRATIC, steps, result, "")

                    }

                    disc.isZero -> {

                        val x = negB / twoA

                        steps += Step(

                            "\\Delta = 0, so there is exactly one (repeated) real root",

                            "${variable} = \\frac{-b}{2a} = \\frac{${negB.toLatex()}}{${twoA.toLatex()}}"

                        )

                        steps += Step("Evaluate the quotient", "${variable} = ${x.toLatex()}")

                        return Solution(Kind.SOLVE_QUADRATIC, steps, "${variable} = ${x.toLatex()}", "")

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

                            return Solution(Kind.SOLVE_QUADRATIC, steps, "${variable} = ${x1.toLatex()}, \\; ${variable} = ${x2.toLatex()}", "")

                        } else {

                            steps += Step(

                                "\\sqrt{\\Delta} = \\sqrt{${disc.toLatex()}}",

                                "${variable} = \\frac{${negB.toLatex()} \\pm \\sqrt{${disc.toLatex()}}}{${twoA.toLatex()}}"

                            )

                            // try to simplify (-b ± √Δ)/(2a) as p/q ± (√Δ)/2a

                            val realPart = negB / twoA

                            val radLatex = radicalLatex(disc, twoA)

                            val result = if (realPart.isZero) "$variable = \\pm $radLatex" else "$variable = ${realPart.toLatex()} \\pm $radLatex"

                            steps += Step("Split the fraction", result)

                            return Solution(Kind.SOLVE_QUADRATIC, steps, result, "")

                        }

                    }

                }

            }

            else -> return Solution(

                Kind.UNSUPPORTED,

                emptyList(),

                "",

                "Only linear and quadratic equations are supported; this one has degree $degree."

            )

        }

    }

}
