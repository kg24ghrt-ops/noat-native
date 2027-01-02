package dev.paperlab.noatnative.math.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SOLVE_LINEAR / SOLVE_QUADRATIC / DIFFERENTIATE / UNSUPPORTED coverage. */
class SolverEquationTest {

    @Test
    fun `linear equation solves exactly`() {
        val s = StepSolver.solve("2x + 3 = 7")
        assertEquals(Kind.SOLVE_LINEAR, s.kind)
        assertEquals("x = 2", s.resultLatex)
        assertTrue(s.steps.any { it.latex.contains("2x = 4") })
    }

    @Test
    fun `linear equation with decimal coefficients`() {
        val s = StepSolver.solve("0.5x + 1 = 2")
        assertEquals(Kind.SOLVE_LINEAR, s.kind)
        assertEquals("x = 2", s.resultLatex)
    }

    @Test
    fun `linear equation with fraction coefficients`() {
        val s = StepSolver.solve("\\frac{x}{3} + 1 = 2")
        assertEquals(Kind.SOLVE_LINEAR, s.kind)
        assertEquals("x = 3", s.resultLatex)
    }

    @Test
    fun `inconsistent equation has no solution`() {
        val s = StepSolver.solve("x + 1 = x + 2")
        assertEquals(Kind.SOLVE_LINEAR, s.kind)
        assertEquals("\\text{no solution}", s.resultLatex)
        assertTrue(s.message.contains("impossible", ignoreCase = true) || s.message.isNotEmpty())
    }

    @Test
    fun `identity equation has infinitely many solutions`() {
        val s = StepSolver.solve("x + 1 = x + 1")
        assertEquals(Kind.SOLVE_LINEAR, s.kind)
        assertEquals("\\text{infinitely many solutions}", s.resultLatex)
    }

    @Test
    fun `numbers-only true equation holds`() {
        val s = StepSolver.solve("2 + 3 = 5")
        assertEquals(Kind.EVALUATE, s.kind)
        assertTrue(s.message.contains("holds", ignoreCase = true))
    }

    @Test
    fun `numbers-only false equation does not hold`() {
        val s = StepSolver.solve("2 + 3 = 6")
        assertEquals(Kind.EVALUATE, s.kind)
        assertTrue(s.message.contains("does not hold", ignoreCase = true))
    }

    @Test
    fun `quadratic with two rational roots`() {
        val s = StepSolver.solve("x^{2} - 5x + 6 = 0")
        assertEquals(Kind.SOLVE_QUADRATIC, s.kind)
        assertTrue(s.resultLatex.contains("2"))
        assertTrue(s.resultLatex.contains("3"))
        assertTrue(s.steps.any { it.latex.contains("\\Delta") })
    }

    @Test
    fun `quadratic repeated root`() {
        val s = StepSolver.solve("x^{2} - 4x + 4 = 0")
        assertEquals(Kind.SOLVE_QUADRATIC, s.kind)
        assertEquals("x = 2", s.resultLatex)
    }

    @Test
    fun `quadratic complex roots`() {
        val s = StepSolver.solve("x^{2} + 1 = 0")
        assertEquals(Kind.SOLVE_QUADRATIC, s.kind)
        assertEquals("x = \\pm i", s.resultLatex)
    }

    @Test
    fun `quadratic complex roots general form`() {
        val s = StepSolver.solve("x^{2} + 2x + 5 = 0")
        assertEquals(Kind.SOLVE_QUADRATIC, s.kind)
        // roots: -1 ± 2i
        assertTrue(s.resultLatex.contains("i"))
        assertTrue(s.resultLatex.contains("-1"))
        assertTrue(s.resultLatex.contains("2"))
    }

    @Test
    fun `quadratic irrational roots simplify the radical`() {
        val s = StepSolver.solve("x^{2} - 2 = 0")
        assertEquals(Kind.SOLVE_QUADRATIC, s.kind)
        assertTrue(s.resultLatex.contains("\\sqrt{2}"))
    }

    @Test
    fun `cubic equation is solved via the polynomial engine`() {
        val s = StepSolver.solve("x^{3} = 1")
        // Since the Commons Math integration, cubics solve: x = 1 and a complex conjugate pair.
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertTrue(s.resultLatex.contains("x = 1"))
        assertTrue(s.steps.isNotEmpty())
    }

    @Test
    fun `multiple free symbols unsupported`() {
        val s = StepSolver.solve("x + y = 3")
        assertEquals(Kind.UNSUPPORTED, s.kind)
        assertTrue(s.message.contains("y") || s.message.contains("multiple", ignoreCase = true))
    }

    @Test
    fun `derivative of cubic polynomial`() {
        val s = StepSolver.solve("\\frac{d}{dx} x^{3}")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        assertEquals("3x^{2}", s.resultLatex)
    }

    @Test
    fun `product rule on x sin x`() {
        val s = StepSolver.solve("\\frac{d}{dx} (x \\cdot \\sin(x))")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        // sin(x) + x cos(x), either order acceptable
        val r = s.resultLatex
        assertTrue(r.contains("\\sin"))
        assertTrue(r.contains("\\cos"))
        assertTrue(r.contains("x"))
    }

    @Test
    fun `chain rule on sin of 2x`() {
        val s = StepSolver.solve("\\frac{d}{dx} \\sin(2x)")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        assertEquals("2\\cos\\left(2x\\right)", s.resultLatex)
    }

    @Test
    fun `derivative of polynomial sum`() {
        val s = StepSolver.solve("\\frac{d}{dx} (x^{2} + 3x + 2)")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        assertEquals("2x + 3", s.resultLatex)
    }

    @Test
    fun `derivative of ln x`() {
        val s = StepSolver.solve("\\frac{d}{dx} \\ln(x)")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        assertTrue(s.resultLatex.contains("\\frac"))
        assertTrue(s.resultLatex.contains("x"))
    }

    @Test
    fun `derivative of equation is unsupported`() {
        val s = StepSolver.solve("\\frac{d}{dx} x = 1")
        assertEquals(Kind.UNSUPPORTED, s.kind)
    }

    @Test
    fun `garbage input never throws`() {
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("\\frac{").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("2 +").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("\\pm x").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("x = 1 = 2").kind)
        assertEquals(Kind.UNSUPPORTED, StepSolver.solve("(((").kind)
    }

    @Test
    fun `power rule on sqrt`() {
        val s = StepSolver.solve("\\frac{d}{dx} \\sqrt{x}")
        assertEquals(Kind.DIFFERENTIATE, s.kind)
        assertTrue(s.resultLatex.contains("x"))
    }
}
