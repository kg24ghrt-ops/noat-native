package dev.paperlab.noatnative.math.solver

/**
 * jlatexmath-compatible LaTeX printer for [Expr]. Uses only commands jlatexmath handles
 * (\frac, \sqrt, ^, \cdot, \pm, \pi, \Delta, \infty) plus plain ASCII letters.
 */

private const val P_ADD = 10   // + -
private const val P_MUL = 20   // * / juxtaposition
private const val P_POW = 30   // ^
private const val P_ATOM = 40  // atoms, functions

/** Upright English words inside LaTeX (for formula strings that the math engine typesets). */
fun mathText(words: String): String = "\\text{$words}"

/** Spacing + upright English words, used where the words follow a formula. */
fun mathGapText(words: String): String = "\\;\\text{$words}"

fun exprLatex(e: Expr): String = print(e, 0).text

private data class Printed(val text: String, val prec: Int)

private fun print(e: Expr, parentPrec: Int): Printed {
    val p = when (e) {
        is Expr.Num -> Printed(e.value.toLatex(), P_ATOM)
        is Expr.Const -> Printed(if (e.kind == ConstKind.PI) "\\pi" else "e", P_ATOM)
        is Expr.Symbol -> Printed(e.name, P_ATOM)
        is Expr.Add -> bin(e.left, " + ", e.right, P_ADD, false)
        is Expr.Sub -> bin(e.left, " - ", e.right, P_ADD, false)
        is Expr.Mul -> mulLatex(e)
        is Expr.Div -> Printed("\\frac{${exprLatex(e.left)}}{${exprLatex(e.right)}}", P_ATOM)
        is Expr.Neg -> negLatex(e.inner)
        is Expr.Pow -> Printed("${print(e.base, P_POW).text}^{${exprLatex(e.exp)}}", P_POW)
        is Expr.Sqrt -> {
            val idx = if (e.index == 2) "" else "[${e.index}]"
            Printed("\\sqrt$idx{${exprLatex(e.inner)}}", P_ATOM)
        }
        is Expr.Func -> Printed("\\${e.name}\\left(${exprLatex(e.arg)}\\right)", P_ATOM)
        is Expr.Abs -> Printed("\\left|${exprLatex(e.inner)}\\right|", P_ATOM)
    }
    return if (p.prec < parentPrec) Printed("\\left(${p.text}\\right)", P_ATOM) else p
}

private fun bin(left: Expr, op: String, right: Expr, prec: Int, rAssoc: Boolean): Printed {
    val l = print(left, prec)
    val rPrec = if (rAssoc) prec else prec + 1
    val r = print(right, rPrec)
    return Printed("${l.text}$op${r.text}", prec)
}

private fun negLatex(inner: Expr): Printed {
    // - (a + b) needs parens; - x is just -x.
    val body = when (inner) {
        is Expr.Add, is Expr.Sub -> "\\left(${exprLatex(inner)}\\right)"
        else -> exprLatex(inner)
    }
    return Printed("-$body", P_ADD)
}

private fun mulLatex(e: Expr.Mul): Printed {
    val (left, right) = e
    val leftNum = left as? Expr.Num
    if (leftNum != null) {
        if (leftNum.value.isOne) return print(right, P_MUL)
        val r = print(right, P_MUL)
        // Number directly against a sum needs \cdot: 2 \cdot (x + 1)
        return if (right is Expr.Add || right is Expr.Sub) {
            Printed("${leftNum.value.toLatex()} \\cdot ${r.text}", P_MUL)
        } else {
            Printed("${leftNum.value.toLatex()}${r.text}", P_MUL)
        }
    }
    val l = print(left, P_MUL)
    val r = print(right, P_MUL + 1)
    return Printed("${l.text} \\cdot ${r.text}", P_MUL)
}
