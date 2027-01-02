package dev.paperlab.noatnative.math.solver

import java.math.BigInteger

/**
 * Exact rational number backed by [BigInteger] numerator/denominator.
 * Always normalized: denominator > 0, numerator and denominator coprime.
 * Immutable and safe to share.
 */
class Rational private constructor(val num: BigInteger, val den: BigInteger) : Comparable<Rational> {

    companion object {
        val ZERO = Rational(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Rational(BigInteger.ONE, BigInteger.ONE)

        /** Builds a normalized rational. Throws [ArithmeticException] on zero denominator. */
        fun of(num: BigInteger, den: BigInteger = BigInteger.ONE): Rational {
            if (den.signum() == 0) throw ArithmeticException("zero denominator")
            var n = num
            var d = den
            if (d.signum() < 0) { n = n.negate(); d = d.negate() }
            if (n.signum() == 0) return ZERO
            val g = n.gcd(d)
            if (g != BigInteger.ONE) { n = n.divide(g); d = d.divide(g) }
            return Rational(n, d)
        }

        fun of(value: Long): Rational = of(BigInteger.valueOf(value))
        fun of(num: Int): Rational = of(BigInteger.valueOf(num.toLong()))
        fun of(num: Int, den: Int): Rational = of(BigInteger.valueOf(num.toLong()), BigInteger.valueOf(den.toLong()))
        fun of(num: Long, den: Long): Rational = of(BigInteger.valueOf(num), BigInteger.valueOf(den))

        /** Exact nth root, or null when not a perfect-power quotient. */
        fun nthRootIfPerfectPower(r: Rational, n: Int): Rational? {
            if (n <= 0) return null
            val a = nthRoot(r.num, n) ?: return null
            val b = nthRoot(r.den, n) ?: return null
            return of(a, b)
        }

        private fun nthRoot(v: java.math.BigInteger, n: Int): java.math.BigInteger? {
            if (v.signum() < 0) return null
            if (v.signum() == 0) return BigInteger.ZERO
            var lo = BigInteger.ONE
            var hi = v.max(BigInteger.valueOf(2))
            var best = BigInteger.ZERO
            while (lo <= hi) {
                val mid = lo.add(hi).shiftRight(1)
                val p = mid.pow(n)
                when (p.compareTo(v)) {
                    0 -> return mid
                    1 -> { hi = mid.subtract(BigInteger.ONE) }
                    else -> { best = mid; lo = mid.add(BigInteger.ONE) }
                }
            }
            return null
        }

        /** Parses an integer or decimal literal like "3", "2.5", ".25", "10." */
        fun ofDecimal(text: String): Rational? {
            val s = text.trim()
            if (s.isEmpty()) return null
            val neg = s.startsWith("-")
            val body = if (neg || s.startsWith("+")) s.substring(1) else s
            val dot = body.indexOf('.')
            val intPart = if (dot < 0) body else body.substring(0, dot)
            val fracPart = if (dot < 0) "" else body.substring(dot + 1)
            if (intPart.isEmpty() && fracPart.isEmpty()) return null
            if (!intPart.all { it.isDigit() } || !fracPart.all { it.isDigit() }) return null
            val digits = (intPart.ifEmpty { "0" } + fracPart).trimStart('0')
            val scale = fracPart.length
            var n = if (digits.isEmpty()) BigInteger.ZERO else BigInteger(digits)
            if (neg && n.signum() != 0) n = n.negate()
            return of(n, BigInteger.TEN.pow(scale))
        }

        /** BigInteger square root (floor) or null if not a perfect square. */
        fun sqrtIfPerfectSquare(r: Rational): Rational? {
            val n = r.num; val d = r.den
            if (n.signum() < 0) return null
            val ns = n.sqrt(); if (ns * ns != n) return null
            val ds = d.sqrt(); if (ds * ds != d) return null
            return of(ns, ds)
        }
    }

    val isZero: Boolean get() = num.signum() == 0
    val isOne: Boolean get() = num == den
    val signum: Int get() = num.signum()
    val isInteger: Boolean get() = den.equals(BigInteger.ONE)

    fun abs(): Rational = if (num.signum() >= 0) this else Rational(num.negate(), den)
    fun negate(): Rational = Rational(num.negate(), den)

    operator fun plus(o: Rational): Rational =
        of(num * o.den + o.num * den, den * o.den)

    operator fun minus(o: Rational): Rational =
        of(num * o.den - o.num * den, den * o.den)

    operator fun times(o: Rational): Rational = of(num * o.num, den * o.den)

    operator fun div(o: Rational): Rational {
        if (o.isZero) throw ArithmeticException("division by zero")
        return of(num * o.den, den * o.num)
    }

    override fun compareTo(o: Rational): Int = (num * o.den).compareTo(o.num * den)

    override fun equals(other: Any?): Boolean =
        other is Rational && num == other.num && den == other.den

    override fun hashCode(): Int = 31 * num.hashCode() + den.hashCode()

    /** Integer value if [isInteger], else null. */
    fun toBigIntegerOrNull(): BigInteger? = if (isInteger) num.divide(den) else null

    /** Largest integer <= this value. */
    fun floorToBigInteger(): BigInteger =
        num.divide(den).let { if (num.signum() < 0 && num.remainder(den).signum() != 0) it - BigInteger.ONE else it }

    /** Decimal expansion trimmed to [maxDecimals] places; "" never happens (always some digits or integer). */
    fun toDecimalString(maxDecimals: Int = 6): String {
        if (isInteger) return num.divide(den).toString()
        val neg = num.signum() < 0
        val absNum = num.abs()
        val intPart = absNum.divide(den)
        var rem = absNum.remainder(den)
        val sb = StringBuilder()
        if (neg) sb.append('-')
        sb.append(intPart).append('.')
        var count = 0
        while (rem.signum() != 0 && count < maxDecimals) {
            rem *= BigInteger.TEN
            val digit = rem.divide(den)
            rem = rem.remainder(den)
            sb.append(digit)
            count++
        }
        return sb.toString()
    }

    /** jlatexmath-compatible LaTeX: integer, or \frac{p}{q}. */
    fun toLatex(): String {
        if (isInteger) return num.divide(den).toString()
        val p = num.abs(); val body = "\\frac{$p}{$den}"
        return if (num.signum() < 0) "-$body" else body
    }

    /** Double approximation; only for display/eval fallback, not for exact work. */
    fun toDouble(): Double = num.toDouble() / den.toDouble()

    override fun toString(): String = if (isInteger) num.divide(den).toString() else "$num/$den"
}
