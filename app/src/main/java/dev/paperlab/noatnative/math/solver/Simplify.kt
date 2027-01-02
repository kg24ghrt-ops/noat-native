package dev.paperlab.noatnative.math.solver

/** Bottom-up simplification: constant folding, identities, like-term combining. */
object Simplify {

    /** Simplifies [e] recursively; never throws (division by zero leaves the node folded as-is). */
    fun simplify(e: Expr): Expr = when (e) {
        is Expr.Num, is Expr.Const, is Expr.Symbol -> e
        is Expr.Add -> foldAddSub(true, simplify(e.left), simplify(e.right))
        is Expr.Sub -> foldAddSub(false, simplify(e.left), simplify(e.right))
        is Expr.Neg -> when (val s = simplify(e.inner)) {
            is Expr.Neg -> s.inner
            is Expr.Num -> Expr.Num(s.value.negate())
            else -> Expr.Neg(s)
        }
        is Expr.Mul -> foldMul(simplify(e.left), simplify(e.right))
        is Expr.Div -> foldDiv(simplify(e.left), simplify(e.right))
        is Expr.Pow -> foldPow(simplify(e.base), simplify(e.exp))
        is Expr.Sqrt -> Expr.Sqrt(simplify(e.inner), e.index)
        is Expr.Func -> Expr.Func(e.name, simplify(e.arg))
        is Expr.Abs -> Expr.Abs(simplify(e.inner))
    }

    private fun isZero(e: Expr): Boolean = e is Expr.Num && e.value.isZero
    private fun isOne(e: Expr): Boolean = e is Expr.Num && e.value.isOne

    private fun foldAddSub(add: Boolean, l: Expr, r: Expr): Expr {
        if (isZero(l)) return if (add) r else Expr.Neg(r)
        if (isZero(r)) return l
        if (l is Expr.Num && r is Expr.Num) {
            return Expr.Num(if (add) l.value + r.value else l.value - r.value)
        }
        // a - (-b) = a + b ; a + (-b) = a - b
        if (r is Expr.Neg) return foldAddSub(!add, l, r.inner)
        return if (add) Expr.Add(l, r) else Expr.Sub(l, r)
    }

    private fun foldMul(l: Expr, r: Expr): Expr {
        if (isZero(l) || isZero(r)) return Expr.ZERO
        if (isOne(l)) return r
        if (isOne(r)) return l
        if (l is Expr.Num && r is Expr.Num) return Expr.Num(l.value * r.value)

        // Flatten products, tracking numeric coefficient and sign.
        var coeff = Rational.ONE
        var sign = 1
        val factors = mutableListOf<Expr>()
        fun add(t: Expr) {
            when (t) {
                is Expr.Num -> coeff *= t.value
                is Expr.Neg -> { sign = -sign; add(t.inner) }
                is Expr.Mul -> { add(t.left); add(t.right) }
                else -> factors += t
            }
        }
        add(l); add(r)

        // Group identical/related factors: x^{a} * x^{b} -> x^{a+b}, x * x -> x^2.
        val groups = LinkedHashMap<String, Pair<Expr, Rational>>() // key -> (base, totalExponent)
        for (f in factors) {
            val (base, exp) = when (f) {
                is Expr.Pow -> {
                    val e = (f.exp as? Expr.Num)?.value
                    if (e != null) f.base to e else f to Rational.ONE
                }
                else -> f to Rational.ONE
            }
            val key = exprLatex(base)
            val cur = groups[key]
            if (cur == null) groups[key] = base to exp else groups[key] = cur.first to (cur.second + exp)
        }
        val merged = groups.values.map { (base, exp) ->
            if (exp.isOne) base else Expr.Pow(base, Expr.Num(exp))
        }
        val rest: Expr? = when (merged.size) {
            0 -> null
            1 -> merged[0]
            else -> merged.reduce { a, b -> Expr.Mul(a, b) }
        }
        val absCoeff = coeff.abs()
        var result: Expr = when {
            rest == null -> Expr.Num(absCoeff)
            absCoeff.isOne -> rest
            else -> Expr.Mul(Expr.Num(absCoeff), rest)
        }
        if (sign < 0 || coeff.signum < 0) result = Expr.Neg(result)
        return if (sign == 0) Expr.ZERO else result
    }

    private fun foldDiv(l: Expr, r: Expr): Expr {
        if (isZero(l)) return Expr.ZERO
        if (isOne(r)) return l
        if (l is Expr.Num && r is Expr.Num) {
            if (r.value.isZero) return Expr.Div(l, r) // leave; API boundary reports it
            return Expr.Num(l.value / r.value)
        }
        return Expr.Div(l, r)
    }

    private fun foldPow(base: Expr, exp: Expr): Expr {
        if (base is Expr.Num && exp is Expr.Num && exp.value.isInteger) {
            val n = exp.value.toBigIntegerOrNull()!!
            if (n.signum() >= 0 && n.bitLength() < 32) {
                var acc = Rational.ONE
                repeat(n.toInt()) { acc *= base.value }
                return Expr.Num(acc)
            }
            if (n.signum() < 0 && n.negate().bitLength() < 32) {
                var acc = Rational.ONE
                repeat(n.negate().toInt()) { acc *= base.value }
                if (acc.isZero) return Expr.Pow(base, exp)
                return Expr.Num(Rational.ONE / acc)
            }
        }
        if (isOne(base)) return Expr.ONE
        if (isZero(base)) {
            return if (exp is Expr.Num && exp.value.signum > 0) Expr.ZERO else Expr.Pow(base, exp)
        }
        if (exp is Expr.Num && exp.value.isZero) return Expr.ONE
        if (exp is Expr.Num && exp.value.isOne) return base
        return Expr.Pow(base, exp)
    }

    /** Numeric coefficient of a product, or null when not a bare number. */
    private fun numCoeff(e: Expr): Rational? = (e as? Expr.Num)?.value

    /** Extracts (coefficient, rest) from a term: 3x^2 → (3, x^2); 5 → (5, null). */
    fun splitTerm(e: Expr): Pair<Rational, Expr?> = when (e) {
        is Expr.Num -> e.value to null
        is Expr.Neg -> {
            val (c, rest) = splitTerm(e.inner)
            c.negate() to rest
        }
        is Expr.Mul -> {
            var coeff = Rational.ONE
            val factors = mutableListOf<Expr>()
            fun collect(t: Expr) {
                when (t) {
                    is Expr.Num -> coeff *= t.value
                    is Expr.Mul -> { collect(t.left); collect(t.right) }
                    is Expr.Neg -> { coeff = coeff.negate(); collect(t.inner) }
                    else -> factors += t
                }
            }
            collect(e)
            val rest: Expr? = when (factors.size) {
                0 -> null
                1 -> factors[0]
                else -> factors.reduce { a, b -> Expr.Mul(a, b) }
            }
            coeff to rest
        }
        is Expr.Div -> {
            val den = e.right
            if (den is Expr.Num && !den.value.isZero) {
                val (c, rest) = splitTerm(e.left)
                (c / den.value) to rest
            } else Rational.ONE to e
        }
        else -> Rational.ONE to e
    }

    /** Exact rational square root, or null when not a perfect-square quotient. */
    fun sqrtOrNull(r: Rational): Rational? = Rational.sqrtIfPerfectSquare(r)

    /** Structural key used to detect like terms. */
    fun termKey(rest: Expr?): String = rest?.let { exprLatex(it) } ?: ""

    data class Term(val coeff: Rational, val rest: Expr?)

    /** Flattens an Add/Sub chain into signed terms. */
    fun collectTerms(e: Expr, sign: Int = 1): List<Term> = when (e) {
        is Expr.Add -> collectTerms(e.left, sign) + collectTerms(e.right, sign)
        is Expr.Sub -> collectTerms(e.left, sign) + collectTerms(e.right, -sign)
        is Expr.Neg -> collectTerms(e.inner, -sign)
        else -> {
            val (c, rest) = splitTerm(e)
            listOf(Term(if (sign < 0) c.negate() else c, rest))
        }
    }

    /**
     * Combines like terms in [e] and renders a canonical sum (terms sorted by
     * degree then by key). Returns the simplified expression tree.
     */
    fun combineLikeTerms(e: Expr): Expr {
        val terms = collectTerms(simplify(e))
        val groups = LinkedHashMap<String, Pair<Rational, Expr?>>()
        for (t in terms) {
            val key = termKey(t.rest)
            val cur = groups[key]
            if (cur == null) groups[key] = t.coeff to t.rest else groups[key] = (cur.first + t.coeff) to cur.second
        }
        val merged = groups.values.filter { !it.first.isZero }
        if (merged.isEmpty()) return Expr.ZERO
        val sorted = merged.sortedWith(compareByDescending<Pair<Rational, Expr?>> { termDegree(it.second) }.thenBy { termKey(it.second) })
        var acc: Expr? = null
        for ((coeff, rest) in sorted) {
            val term: Expr = if (rest == null) Expr.Num(coeff.abs()) else {
                val c = coeff.abs()
                if (c.isOne) rest else Expr.Mul(Expr.Num(c), rest)
            }
            val signed: Expr = if (coeff.signum < 0) Expr.Neg(term) else term
            acc = when (acc) {
                null -> signed
                else -> if (coeff.signum < 0) Expr.Sub(acc, term) else Expr.Add(acc, term)
            }
        }
        return acc!!
    }

    private fun termDegree(rest: Expr?): Int = when (rest) {
        null -> 0
        is Expr.Symbol -> 1
        is Expr.Pow -> termDegree(rest.base) * ((rest.exp as? Expr.Num)?.value?.toDouble()?.toInt() ?: 1)
        is Expr.Mul -> {
            var d = 0
            fun add(t: Expr) {
                when (t) {
                    is Expr.Mul -> { add(t.left); add(t.right) }
                    is Expr.Neg -> add(t.inner)
                    else -> d += termDegree(t)
                }
            }
            add(rest)
            d
        }
        is Expr.Func -> 1
        is Expr.Abs -> termDegree(rest.inner)
        else -> 1
    }

    /**
     * Extracts polynomial coefficients (low→high degree) of [e] in [variable], or null when
     * [e] is not a polynomial in that variable (sqrt/func/division-by-variable etc.).
     */
    fun toPolynomial(e: Expr, variable: String): List<Rational>? {
        return when (e) {
            is Expr.Num -> listOf(e.value)
            is Expr.Const -> null // π, e — not polynomial
            is Expr.Symbol -> if (e.name == variable) listOf(Rational.ZERO, Rational.ONE) else null
            is Expr.Add -> polyAdd(toPolynomial(e.left, variable), toPolynomial(e.right, variable))
            is Expr.Sub -> polyAdd(toPolynomial(e.left, variable), toPolynomial(e.right, variable)?.map { it.negate() })
            is Expr.Neg -> toPolynomial(e.inner, variable)?.map { it.negate() }
            is Expr.Mul -> polyMul(toPolynomial(e.left, variable), toPolynomial(e.right, variable))
            is Expr.Div -> {
                val den = toPolynomial(e.right, variable)
                if (den != null && den.size == 1 && !den[0].isZero) {
                    toPolynomial(e.left, variable)?.map { it / den[0] }
                } else null
            }
            is Expr.Pow -> {
                val exp = (e.exp as? Expr.Num)?.value?.takeIf { it.isInteger }?.toBigIntegerOrNull()?.toInt()
                if (exp == null || exp < 0) return null
                var acc: List<Rational> = listOf(Rational.ONE)
                val base = toPolynomial(e.base, variable) ?: return null
                repeat(exp) {
                    acc = polyMul(acc, base) ?: return null
                }
                acc
            }
            is Expr.Sqrt, is Expr.Func, is Expr.Abs -> null
        }
    }

    private fun polyAdd(a: List<Rational>?, b: List<Rational>?): List<Rational>? {
        if (a == null || b == null) return null
        val n = maxOf(a.size, b.size)
        val out = ArrayList<Rational>(n)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { Rational.ZERO } + b.getOrElse(i) { Rational.ZERO }
            out += x
        }
        return out
    }

    private fun polyMul(a: List<Rational>?, b: List<Rational>?): List<Rational>? {
        if (a == null || b == null) return null
        if (a.isEmpty() || b.isEmpty()) return listOf(Rational.ZERO)
        val out = ArrayList(List(a.size + b.size - 1) { Rational.ZERO })
        for (i in a.indices) {
            for (j in b.indices) {
                out[i + j] = out[i + j] + a[i] * b[j]
            }
        }
        return out
    }
}
