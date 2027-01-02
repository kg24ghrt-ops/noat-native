package dev.paperlab.noatnative.math.solver

/** Named constants that are not rational numbers. */
enum class ConstKind { PI, E }

/**
 * Symbolic expression AST. Pure data; no Android imports.
 *
 * Notes:
 * - [Neg] is kept as a node so printing and differentiation can render negation cleanly.
 * - [Func] covers sin, cos, tan, ln, log (base 10) and exp.
 * - [Sqrt] carries a root index (2 for ordinary square root).
 */
sealed class Expr {
    data class Num(val value: Rational) : Expr()
    data class Const(val kind: ConstKind) : Expr()
    data class Symbol(val name: String) : Expr()
    data class Add(val left: Expr, val right: Expr) : Expr()
    data class Sub(val left: Expr, val right: Expr) : Expr()
    data class Mul(val left: Expr, val right: Expr) : Expr()
    data class Div(val left: Expr, val right: Expr) : Expr()
    data class Neg(val inner: Expr) : Expr()
    data class Pow(val base: Expr, val exp: Expr) : Expr()
    data class Sqrt(val inner: Expr, val index: Int = 2) : Expr()
    data class Func(val name: String, val arg: Expr) : Expr()
    data class Abs(val inner: Expr) : Expr()

    companion object {
        val ZERO = Num(Rational.ZERO)
        val ONE = Num(Rational.ONE)
    }
}

/** Collects the set of free symbol names in [e] (constants PI/E are not symbols). */
fun freeSymbols(e: Expr): Set<String> {
    val out = mutableSetOf<String>()
    fun walk(x: Expr) {
        when (x) {
            is Expr.Num, is Expr.Const -> Unit
            is Expr.Symbol -> out.add(x.name)
            is Expr.Add -> { walk(x.left); walk(x.right) }
            is Expr.Sub -> { walk(x.left); walk(x.right) }
            is Expr.Mul -> { walk(x.left); walk(x.right) }
            is Expr.Div -> { walk(x.left); walk(x.right) }
            is Expr.Neg -> walk(x.inner)
            is Expr.Pow -> { walk(x.base); walk(x.exp) }
            is Expr.Sqrt -> walk(x.inner)
            is Expr.Func -> walk(x.arg)
            is Expr.Abs -> walk(x.inner)
        }
    }
    walk(e)
    return out
}

/** True when [e] contains no [Expr.Symbol] at all (constants still allowed). */
fun hasNoFreeSymbols(e: Expr): Boolean = freeSymbols(e).isEmpty()

/** True when [e] contains the given symbol. */
fun containsSymbol(e: Expr, name: String): Boolean = name in freeSymbols(e)

/** Structural size, used to pick smaller error messages and avoid pathological recursion. */
fun sizeOf(e: Expr): Int = when (e) {
    is Expr.Num, is Expr.Const, is Expr.Symbol -> 1
    is Expr.Add -> 1 + sizeOf(e.left) + sizeOf(e.right)
    is Expr.Sub -> 1 + sizeOf(e.left) + sizeOf(e.right)
    is Expr.Mul -> 1 + sizeOf(e.left) + sizeOf(e.right)
    is Expr.Div -> 1 + sizeOf(e.left) + sizeOf(e.right)
    is Expr.Neg -> 1 + sizeOf(e.inner)
    is Expr.Pow -> 1 + sizeOf(e.base) + sizeOf(e.exp)
    is Expr.Sqrt -> 1 + sizeOf(e.inner)
    is Expr.Func -> 1 + sizeOf(e.arg)
    is Expr.Abs -> 1 + sizeOf(e.inner)
}
