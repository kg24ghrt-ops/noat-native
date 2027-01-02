package dev.paperlab.noatnative.math.solver

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.max

/**
 * Polynomial backends for [StepSolver]: exact factoring by x^k, the rational-root theorem
 * with exact [Rational] arithmetic and synthetic-division deflation, plus Newton polishing
 * (≤ 5 iterations, complex) of numerical roots and multiplicity grouping.
 *
 * Exact [Rational] arithmetic throughout — irrational remaining factors are delegated to
 * [NumericEngine.solvePolynomialAll] (Laguerre) by the caller.
 */
object PolynomialRoots {

    /** Distinct rational roots with multiplicity (exact). Empty list for huge coefficients. */
    fun rationalRoots(coeffs: List<Rational>): List<Pair<Rational, Int>> {
        // coeffs are ascending and coeffs[0] != 0 (caller factored x^k out).
        val intCoeffs = clearDenominators(coeffs)
        val n = intCoeffs.size - 1
        if (n <= 0) return emptyList()
        val a0 = intCoeffs[0].abs()
        val an = intCoeffs[n].abs()
        // Trial division only for small coefficients; otherwise defer to the numeric backend.
        if (a0.bitLength() > 40 || an.bitLength() > 40) return emptyList()
        val pDivs = divisors(a0)
        val qDivs = divisors(an)
        val candidates = LinkedHashSet<Rational>()
        for (p in pDivs) {
            candidates += Rational.of(p)
            candidates += Rational.of(p.negate())
            for (q in qDivs) {
                if (q != BigInteger.ONE) {
                    candidates += Rational.of(p, q)
                    candidates += Rational.of(p.negate(), q)
                }
            }
        }
        // Guard rail: a huge divisor product would make the scan quadratic-expensive;
        // skip the rational step and let the numerical solver handle everything.
        if (candidates.size > 5000) return emptyList()
        val result = mutableListOf<Pair<Rational, Int>>()
        var work = coeffs
        for (cand in candidates) {
            val m = multiplicityOf(work, cand)
            if (m > 0) {
                result += cand to m
                work = deflate(work, cand, m)
            }
        }
        return result.sortedBy { it.first.toDouble() }
    }

    /** (x)^k factor extraction: returns (k, coeffs without the k zero low-order terms). */
    fun factorXPowers(coeffs: List<Rational>): Pair<Int, List<Rational>> {
        var shift = 0
        var rest = coeffs
        while (rest.size > 1 && rest[0].isZero) {
            rest = rest.drop(1)
            shift++
        }
        return shift to rest
    }

    /** Exact Horner evaluation: f(r) for ascending-order [coeffs]. */
    fun horner(coeffs: List<Rational>, r: Rational): Rational {
        var acc = Rational.ZERO
        for (i in coeffs.indices.reversed()) acc = acc * r + coeffs[i]
        return acc
    }

    /** Synthetic division by (x - r), once. Caller must know f(r) == 0. */
    fun deflateOnce(coeffs: List<Rational>, r: Rational): List<Rational> {
        val out = ArrayList<Rational>(coeffs.size - 1)
        var carry = coeffs.last()
        out.add(carry)
        for (i in coeffs.size - 2 downTo 1) {
            carry = coeffs[i] + carry * r
            out.add(0, carry)
        }
        return out
    }

    /** Deflate by (x - r) exactly [multiplicity] times. */
    fun deflate(coeffs: List<Rational>, r: Rational, multiplicity: Int): List<Rational> {
        var work = coeffs
        repeat(multiplicity) { work = deflateOnce(work, r) }
        return work
    }

    /** Number of times (x - r) divides [coeffs], exact. */
    fun multiplicityOf(coeffs: List<Rational>, r: Rational): Int {
        var work = coeffs
        var k = 0
        while (work.size > 1 && horner(work, r).signum == 0) {
            work = deflateOnce(work, r)
            k++
        }
        return k
    }

    /** Newton polish (complex, ≤ 5 iterations) of numeric roots against the polynomial [coeffs]. */
    fun newtonPolish(coeffs: List<Rational>, roots: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val c = coeffs.map { it.toDouble() }.toDoubleArray()
        val d = DoubleArray(c.size - 1) { i -> c[i + 1].toDouble() * (i + 1) }
        return roots.map { (re, im) ->
            var z = Complex(re, im)
            repeat(5) {
                val fz = hornerComplex(c, z)
                val fzp = hornerComplex(d, z)
                if (fzp.abs() < 1e-15) return@repeat
                z -= fz / fzp
            }
            z.re to z.im
        }
    }

    /** Snap tiny components: |imag| < 1e-7·max(1, |real|) → 0, |real| < 1e-9 → 0. */
    fun snap(roots: List<Pair<Double, Double>>): List<Pair<Double, Double>> = roots.map { (re, im) ->
        val re2 = if (abs(re) < 1e-9) 0.0 else re
        val im2 = if (abs(im) < 1e-7 * max(1.0, abs(re2))) 0.0 else im
        re2 to im2
    }

    /** Groups roots equal within 1e-7 (relative) with multiplicity. Keeps first-seen order. */
    fun groupMultiplicity(roots: List<Pair<Double, Double>>): List<Pair<Pair<Double, Double>, Int>> {
        val used = BooleanArray(roots.size)
        val out = mutableListOf<Pair<Pair<Double, Double>, Int>>()
        for (i in roots.indices) {
            if (used[i]) continue
            var m = 1
            for (j in i + 1 until roots.size) {
                if (!used[j] && approxEq(roots[i], roots[j])) {
                    used[j] = true
                    m++
                }
            }
            out += roots[i] to m
        }
        return out
    }

    private fun approxEq(a: Pair<Double, Double>, b: Pair<Double, Double>): Boolean {
        val scale = max(1.0, max(abs(a.first), abs(b.first)))
        val scaleIm = max(1.0, max(abs(a.second), abs(b.second)))
        return abs(a.first - b.first) < 1e-7 * scale && abs(a.second - b.second) < 1e-7 * scaleIm
    }

    private fun clearDenominators(coeffs: List<Rational>): List<BigInteger> {
        var l = BigInteger.ONE
        for (c in coeffs) {
            l = l.multiply(c.den).divide(l.gcd(c.den))
        }
        return coeffs.map { it.num * (l / it.den) }
    }

    private fun divisors(n: BigInteger): List<BigInteger> {
        if (n == BigInteger.ZERO) return listOf(BigInteger.ONE)
        val out = mutableListOf<BigInteger>()
        var v = BigInteger.ONE
        val limit = n.sqrt()
        while (v <= limit) {
            if (n.mod(v).signum() == 0) {
                out += v
                val o = n / v
                if (o != v) out += o
            }
            v = v.add(BigInteger.ONE)
        }
        return out.sorted()
    }

    private fun hornerComplex(c: DoubleArray, z: Complex): Complex {
        var acc = Complex(0.0, 0.0)
        for (i in c.indices.reversed()) acc = acc * z + Complex(c[i], 0.0)
        return acc
    }

    private class Complex(val re: Double, val im: Double) {
        operator fun plus(o: Complex) = Complex(re + o.re, im + o.im)
        operator fun minus(o: Complex) = Complex(re - o.re, im - o.im)
        operator fun times(o: Complex) = Complex(re * o.re - im * o.im, re * o.im + im * o.re)
        operator fun div(o: Complex): Complex {
            val den = o.re * o.re + o.im * o.im
            return Complex((re * o.re + im * o.im) / den, (im * o.re - re * o.im) / den)
        }
        fun abs() = kotlin.math.sqrt(re * re + im * im)
    }
}
