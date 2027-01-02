package dev.paperlab.noatnative.math.solver

/** Symbolic differentiation with a short human-readable trace of rule applications. */
object Differentiate {

    /** Returns (rawDerivative, steps). Throws [UnsupportedOperationException] for a variable-dependent exponent that is not a small non-negative integer power. */
    fun derivative(e: Expr, variable: String): Pair<Expr, List<Step>> {
        val steps = mutableListOf<Step>()
        val raw = diff(ExpandSquareRoots(Simplify.simplify(e)), variable, steps, depth = 0)
        return raw to steps
    }

    /** Rewrites Sqrt(x, 2) as Pow(x, 1/2) and Sqrt(x, n) as Pow(x, 1/n) so the power rule covers them. */
    private fun ExpandSquareRoots(e: Expr): Expr = when (e) {
        is Expr.Sqrt -> Expr.Pow(ExpandSquareRoots(e.inner), Expr.Num(Rational.of(java.math.BigInteger.ONE, java.math.BigInteger.valueOf(e.index.toLong()))))
        is Expr.Add -> Expr.Add(ExpandSquareRoots(e.left), ExpandSquareRoots(e.right))
        is Expr.Sub -> Expr.Sub(ExpandSquareRoots(e.left), ExpandSquareRoots(e.right))
        is Expr.Mul -> Expr.Mul(ExpandSquareRoots(e.left), ExpandSquareRoots(e.right))
        is Expr.Div -> Expr.Div(ExpandSquareRoots(e.left), ExpandSquareRoots(e.right))
        is Expr.Neg -> Expr.Neg(ExpandSquareRoots(e.inner))
        is Expr.Pow -> Expr.Pow(ExpandSquareRoots(e.base), ExpandSquareRoots(e.exp))
        is Expr.Func -> Expr.Func(e.name, ExpandSquareRoots(e.arg))
        is Expr.Abs -> Expr.Abs(ExpandSquareRoots(e.inner))
        is Expr.Num, is Expr.Const, is Expr.Symbol -> e
    }

    private fun diff(e: Expr, v: String, steps: MutableList<Step>, depth: Int): Expr {
        if (depth > 24) throw UnsupportedOperationException("expression too complex to differentiate")
        return when (e) {
            is Expr.Num, is Expr.Const -> Expr.ZERO
            is Expr.Symbol -> {
                if (e.name == v) {
                    Expr.ONE
                } else Expr.ZERO
            }
            is Expr.Add -> Expr.Add(diff(e.left, v, steps, depth + 1), diff(e.right, v, steps, depth + 1))
            is Expr.Sub -> Expr.Sub(diff(e.left, v, steps, depth + 1), diff(e.right, v, steps, depth + 1))
            is Expr.Neg -> Expr.Neg(diff(e.inner, v, steps, depth + 1))
            is Expr.Mul -> {
                val u = e.left; val w = e.right
                val uD = diff(u, v, steps, depth + 1)
                val wD = diff(w, v, steps, depth + 1)
                steps += Step(
                    "Apply the product rule to ${exprLatex(u)} · ${exprLatex(w)}: (u·v)' = u'v + uv'",
                    "${exprLatex(uD)} \\cdot ${exprLatex(w)} + ${exprLatex(u)} \\cdot ${exprLatex(wD)}"
                )
                Expr.Add(Expr.Mul(uD, w), Expr.Mul(u, wD))
            }
            is Expr.Div -> {
                val u = e.left; val w = e.right
                val uD = diff(u, v, steps, depth + 1)
                val wD = diff(w, v, steps, depth + 1)
                steps += Step(
                    "Apply the quotient rule to \\frac{${exprLatex(u)}}{${exprLatex(w)}}: (u/v)' = \\frac{u'v - uv'}{v^2}",
                    "\\frac{${exprLatex(uD)} \\cdot ${exprLatex(w)} - ${exprLatex(u)} \\cdot ${exprLatex(wD)}}{${exprLatex(w)}^2}"
                )
                Expr.Div(Expr.Sub(Expr.Mul(uD, w), Expr.Mul(u, wD)), Expr.Pow(w, Expr.Num(Rational.of(2))))
            }
            is Expr.Pow -> {
                val base = e.base
                val exp = e.exp
                val expHasVar = containsSymbol(exp, v)
                val baseHasVar = containsSymbol(base, v)
                if (!expHasVar) {
                    // Power rule with chain factor for a non-constant base: (u^n)' = n·u^{n-1}·u'
                    val inner = diff(base, v, steps, depth + 1)
                    if (baseHasVar) {
                        val reducedExp = Simplify.simplify(Expr.Sub(exp, Expr.ONE))
                        val middle = "${exprLatex(exp)} ${exprLatex(base)}^{${exprLatex(reducedExp)}}"
                        val rule = "$middle${if (inner is Expr.Num && inner.value.isOne) "" else " \\cdot ${exprLatex(inner)}"}"
                        steps += Step(
                            "Apply the power rule: d/d$v (${exprLatex(base)}^{${exprLatex(exp)}}) = ${exprLatex(exp)} · ${exprLatex(base)}^{${exprLatex(exp)} - 1} · (${exprLatex(base)})'",
                            rule
                        )
                    }
                    return Expr.Mul(Expr.Mul(exp, Expr.Pow(base, Expr.Sub(exp, Expr.ONE))), inner)
                } else if (!baseHasVar) {
                    val inner = diff(exp, v, steps, depth + 1)
                    if (base is Expr.Const && base.kind == ConstKind.E) {
                        steps += Step(
                            "Differentiate e^{${exprLatex(exp)}}: d/d$v e^u = e^u · u'",
                            "e^{${exprLatex(exp)}} \\cdot ${exprLatex(inner)}"
                        )
                        return Expr.Mul(e, inner)
                    }
                    steps += Step(
                        "Differentiate ${exprLatex(base)}^{${exprLatex(exp)}} using a^u = a^u \\ln a · u'",
                        "${exprLatex(e)} \\ln ${exprLatex(base)} \\cdot ${exprLatex(inner)}"
                    )
                    return Expr.Mul(Expr.Mul(e, Expr.Func("ln", base)), inner)
                } else {
                    throw UnsupportedOperationException("differentiation of a variable-dependent exponent is not supported")
                }
            }
            is Expr.Func -> {
                val u = e.arg
                val inner = diff(u, v, steps, depth + 1)
                when (e.name) {
                    "sin" -> { steps += Step("Apply the chain rule: d/d$v sin(${exprLatex(u)}) = cos(${exprLatex(u)}) · (${exprLatex(u)})'", "\\cos(${exprLatex(u)}) \\cdot ${exprLatex(inner)}"); Expr.Mul(Expr.Func("cos", u), inner) }
                    "cos" -> { steps += Step("Apply the chain rule: d/d$v cos(${exprLatex(u)}) = -sin(${exprLatex(u)}) · (${exprLatex(u)})'", "-\\sin(${exprLatex(u)}) \\cdot ${exprLatex(inner)}"); Expr.Neg(Expr.Mul(Expr.Func("sin", u), inner)) }
                    "tan" -> { steps += Step("Apply the chain rule: d/d$v tan(${exprLatex(u)}) = (1/cos²(${exprLatex(u)})) · (${exprLatex(u)})'", "\\frac{${exprLatex(inner)}}{\\cos^{2}(${exprLatex(u)})}"); Expr.Div(inner, Expr.Pow(Expr.Func("cos", u), Expr.Num(Rational.of(2)))) }
                    "ln" -> { steps += Step("Apply the chain rule: d/d$v ln(${exprLatex(u)}) = (${exprLatex(u)})' / ${exprLatex(u)}", "\\frac{${exprLatex(inner)}}{${exprLatex(u)}}"); Expr.Div(inner, u) }
                    "log" -> { steps += Step("Apply the chain rule: d/d$v log(${exprLatex(u)}) = (${exprLatex(u)})' / (${exprLatex(u)} · ln 10)", "\\frac{${exprLatex(inner)}}{${exprLatex(u)} \\cdot \\ln 10}"); Expr.Div(inner, Expr.Mul(u, Expr.Func("ln", Expr.Num(Rational.of(10))))) }
                    "exp" -> { steps += Step("Apply the chain rule: d/d$v exp(${exprLatex(u)}) = exp(${exprLatex(u)}) · (${exprLatex(u)})'", "\\exp(${exprLatex(u)}) \\cdot ${exprLatex(inner)}"); Expr.Mul(e, inner) }
                    else -> throw UnsupportedOperationException("derivative of \\${e.name} is not supported")
                }
            }
            is Expr.Sqrt -> throw UnsupportedOperationException("square roots are expanded before differentiation")
            is Expr.Abs -> {
                val u = e.inner
                val inner = diff(u, v, steps, depth + 1)
                steps += Step("Differentiate |${exprLatex(u)}| as u/|u| · u'", "\\frac{${exprLatex(u)}}{|${exprLatex(u)}|} \\cdot ${exprLatex(inner)}")
                Expr.Mul(Expr.Div(u, e), inner)
            }
        }
    }
}
