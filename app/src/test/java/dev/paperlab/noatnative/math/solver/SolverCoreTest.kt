package dev.paperlab.noatnative.math.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parser, Rational and EVALUATE coverage for the solver. */
class SolverCoreTest {

    @Test
    fun `rational normalizes sign and gcd`() {
        val r = Rational.of(java.math.BigInteger("6"), java.math.BigInteger("-9"))
        assertEquals(Rational.of(-2, 3), r)
        assertEquals(1, r.den.signum())
    }

    @Test
    fun `decimal literals are exact rationals`() {
        assertEquals(Rational.of(5, 2), Rational.ofDecimal("2.5"))
        assertEquals(Rational.of(1, 4), Rational.ofDecimal(".25"))
        assertEquals(Rational.of(0, 1), Rational.ofDecimal("0.0"))
        assertEquals(Rational.ofDecimal("2.5")!! + Rational.ofDecimal("0.5")!!, Rational.of(3))
    }

    @Test
    fun `sqrt of perfect squares is rational`() {
        assertEquals(Rational.of(3), Rational.sqrtIfPerfectSquare(Rational.of(9)))
        assertEquals(Rational.of(5, 7), Rational.sqrtIfPerfectSquare(Rational.of(25, 49)))
        assertEquals(null, Rational.sqrtIfPerfectSquare(Rational.of(2)))
    }

    @Test
    fun `frac parses and evaluates exactly`() {
        val s = StepSolver.solve("\\frac{1}{2} + \\frac{1}{3}")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("\\frac{5}{6}", s.resultLatex)
        assertTrue(s.steps.isNotEmpty())
    }

    @Test
    fun `nth root parses and evaluates`() {
        val s = StepSolver.solve("\\sqrt[3]{27}")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("3", s.resultLatex)
    }

    @Test
    fun `sqrt keeps exact value`() {
        val s = StepSolver.solve("\\sqrt{16} + 1")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("5", s.resultLatex)
    }

    @Test
    fun `implicit multiplication two x`() {
        val s = StepSolver.solve("2x + 3x")
        assertEquals(Kind.SIMPLIFY, s.kind)
        assertEquals("5x", s.resultLatex)
    }

    @Test
    fun `implicit multiplication before parenthesis`() {
        val s = StepSolver.solve("2(3 + 4)")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("14", s.resultLatex)
    }

    @Test
    fun `numeric expression evaluates innermost first`() {
        val s = StepSolver.solve("3 + 4 \\cdot 2")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("11", s.resultLatex)
        // First step folds the multiplication, second folds the addition.
        assertEquals("4 \\cdot 2 = 8", s.steps[0].latex)
        assertEquals("3 + 8 = 11", s.steps[1].latex)
    }

    @Test
    fun `decimal coefficients evaluate exactly`() {
        val s = StepSolver.solve("2.5 + 2.5")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("5", s.resultLatex)
    }

    @Test
    fun `absolute value evaluates`() {
        val s = StepSolver.solve("|3 - 10|")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("7", s.resultLatex)
    }

    @Test
    fun `left right wrappers are ignored`() {
        val s = StepSolver.solve("\\left(2 + 3\\right) \\cdot 2")
        assertEquals(Kind.EVALUATE, s.kind)
        assertEquals("10", s.resultLatex)
    }

    @Test
    fun `braced and unbraced powers parse`() {
        assertEquals("9", StepSolver.solve("3^{2}").resultLatex)
        assertEquals("9", StepSolver.solve("3^2").resultLatex)
        assertEquals("8", StepSolver.solve("2^{3}").resultLatex)
    }

    @Test
    fun `times div cdot commands parse`() {
        assertEquals("12", StepSolver.solve("3 \\times 4").resultLatex)
        assertEquals("5", StepSolver.solve("10 \\div 2").resultLatex)
        assertEquals("6", StepSolver.solve("2 \\cdot 3").resultLatex)
    }

    @Test
    fun `multi-letter identifier is a symbol`() {
        val s = StepSolver.solve("velocity + velocity")
        assertEquals(Kind.SIMPLIFY, s.kind)
        assertEquals("2velocity", s.resultLatex)
    }

    @Test
    fun `subscripts are ignored not fatal`() {
        val s = StepSolver.solve("x_1 + x_1")
        assertEquals(Kind.SIMPLIFY, s.kind)
        assertEquals("2x", s.resultLatex)
    }

    @Test
    fun `pi and e are constants not symbols`() {
        val s = StepSolver.solve("\\pi")
        assertEquals(Kind.EVALUATE, s.kind) // no free symbols
        assertTrue(s.resultLatex.isNotEmpty())
    }

    @Test
    fun `simplify folds numeric product with symbol`() {
        val s = StepSolver.solve("2 \\cdot 3x")
        assertEquals(Kind.SIMPLIFY, s.kind)
        assertEquals("6x", s.resultLatex)
    }

    @Test
    fun `simplify combines powers and orders by degree`() {
        val s = StepSolver.solve("x^{2} + 2x^{2} + 3x + 1")
        assertEquals(Kind.SIMPLIFY, s.kind)
        assertEquals("3x^{2} + 3x + 1", s.resultLatex)
    }

    @Test
    fun `simplify folds constants`() {
        val s = StepSolver.solve("2 + 3x + 4")
        assertEquals("3x + 6", s.resultLatex)
    }

    @Test
    fun `simplify reduces coefficient fractions`() {
        val s = StepSolver.solve("\\frac{x}{2} + \\frac{x}{3}")
        assertEquals("\\frac{5}{6}x", s.resultLatex)
    }

    @Test
    fun `simplify multiplication of powers`() {
        val s = StepSolver.solve("x^{2} \\cdot x^{3}")
        assertEquals("x^{5}", s.resultLatex)
    }
}
