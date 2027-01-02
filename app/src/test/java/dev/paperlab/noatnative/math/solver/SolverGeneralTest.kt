package dev.paperlab.noatnative.math.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SOLVE_POLYNOMIAL / SOLVE_NUMERIC / wide-spectrum evaluation coverage (Apache Commons Math paths). */
class SolverGeneralTest {

    @Test
    fun `cubic with one real root is solved via polynomial solver`() {
        val s = StepSolver.solve("x^{3} - 8 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertTrue(s.resultLatex.contains("x = 2"))
        assertTrue(s.steps.any { it.description.contains("Laguerre") })
    }

    @Test
    fun `quartic with four integer roots`() {
        val s = StepSolver.solve("x^{4} - 10x^{3} + 35x^{2} - 50x + 24 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        for (r in listOf("1", "2", "3", "4")) {
            assertTrue("missing root $r", s.resultLatex.contains("x = $r"))
        }
    }

    @Test
    fun `quintic resolves including complex roots`() {
        val s = StepSolver.solve("x^{5} - 1 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertTrue(s.resultLatex.contains("x = 1"))
        assertTrue(s.resultLatex.contains("i"))
    }

    @Test
    fun `cubic with three real roots`() {
        val s = StepSolver.solve("x^{3} - 6x^{2} + 11x - 6 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        for (r in listOf("1", "2", "3")) {
            assertTrue("missing root $r", s.resultLatex.contains("x = $r"))
        }
    }

    @Test
    fun `transcendental equation solved numerically`() {
        val s = StepSolver.solve("\\cos(x) = x")
        assertEquals(Kind.SOLVE_NUMERIC, s.kind)
        // Dottie number ≈ 0.739085
        assertTrue(s.resultLatex.contains("0.739085"))
        assertTrue(s.steps.any { it.description.contains("Brent") })
        assertTrue(s.steps.none { it.description.contains("verified") && it.description.contains("NaN") })
    }

    @Test
    fun `exponential versus quadratic solved numerically`() {
        val s = StepSolver.solve("e^{x} = x^{2}")
        assertEquals(Kind.SOLVE_NUMERIC, s.kind)
        assertTrue(s.resultLatex.contains("-0.703467"))
    }

    @Test
    fun `transcendental with no real roots in range reports clearly`() {
        val s = StepSolver.solve("e^{x} = 0")
        assertEquals(Kind.UNSUPPORTED, s.kind)
        assertTrue(s.message.contains("No real roots", ignoreCase = true))
    }

    @Test
    fun `arbitrary formula with trig evaluates`() {
        val s = StepSolver.solve("\\sin(0)")
        assertEquals(Kind.EVALUATE, s.kind)
        assertTrue(s.resultLatex.contains("0"))
    }

    @Test
    fun `invalid formula reports the parse error and never throws`() {
        val s = StepSolver.solve("\\frac{")
        assertEquals(Kind.UNSUPPORTED, s.kind)
        assertTrue(s.message.startsWith("Invalid formula"))
    }

    @Test
    fun `pi evaluates approximately with the final answer shown`() {
        val s = StepSolver.solve("\\pi")
        assertEquals(Kind.EVALUATE, s.kind)
        assertTrue(s.resultLatex.isNotEmpty())
    }

    @Test
    fun `unsupported garbage never throws`() {
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("x^^").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("\\sin(").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("()").kind)
    }
}
