package dev.paperlab.noatnative.math.solver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SOLVE_POLYNOMIAL / SOLVE_NUMERIC / wide-spectrum evaluation coverage (Apache Commons Math paths). */
class SolverGeneralTest {

    @Test
    fun `cubic with no rational root is solved via polynomial solver`() {
        val s = StepSolver.solve("x^{3} - x - 1 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertTrue(s.resultLatex.contains("1.324718")) // plastic number
        assertTrue(s.steps.any { it.description.contains("numerical solver") })
    }

    @Test
    fun `x cubed minus two x equals zero solves exactly`() {
        val s = StepSolver.solve("x^{3} - 2x = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals("x = 0, x = \\pm \\sqrt{2}", s.resultLatex)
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
        assertTrue(s.steps.any { it.description.contains("sign changes") })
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

    private fun rootSet(s: Solution): Set<String> =
        s.resultLatex.split(", ").map { it.trim() }.toSet()

    @Test
    fun `x cubed equals zero is one root with multiplicity`() {
        val s = StepSolver.solve("x^{3} = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(setOf("x = 0 \\;\\text{(multiplicity 3)}"), rootSet(s))
    }

    @Test
    fun `x minus one cubed equals zero`() {
        val s = StepSolver.solve("(x - 1)^{3} = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(setOf("x = 1 \\;\\text{(multiplicity 3)}"), rootSet(s))
    }

    @Test
    fun `x squared plus one squared equals zero`() {
        val s = StepSolver.solve("(x^{2} + 1)^{2} = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(setOf("x = i \\;\\text{(multiplicity 2)}", "x = -i \\;\\text{(multiplicity 2)}"), rootSet(s))
    }

    @Test
    fun `cubic x cubed minus eight exact root set`() {
        val s = StepSolver.solve("x^{3} - 8 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(
            setOf("x = 2", "x = -1 \\pm \\sqrt{3} i"),
            rootSet(s)
        )
    }

    @Test
    fun `quartic with four integer roots exact root set`() {
        val s = StepSolver.solve("x^{4} - 10x^{3} + 35x^{2} - 50x + 24 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(setOf("x = 1", "x = 2", "x = 3", "x = 4"), rootSet(s))
    }

    @Test
    fun `x to the fifth minus one exact root set`() {
        val s = StepSolver.solve("x^{5} - 1 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(
            setOf(
                "x = 1",
                "x = 0.309017 - 0.951057i",
                "x = 0.309017 + 0.951057i",
                "x = -0.809017 - 0.587785i",
                "x = -0.809017 + 0.587785i"
            ),
            rootSet(s)
        )
    }

    @Test
    fun `tan x equals zero yields only multiples of pi`() {
        val s = StepSolver.solve("\\tan(x) = 0")
        assertEquals(Kind.SOLVE_NUMERIC, s.kind)
        // No root should be a pole (pi/2 + k*pi); poles must be rejected as non-roots.
        assertTrue(!s.resultLatex.contains("1.570796"))
        assertTrue(!s.resultLatex.contains("4.712389"))
        // And roots that are multiples of pi should be present (0, pi, ...).
        assertTrue(s.resultLatex.contains("x \\approx 0"))
        assertTrue(s.resultLatex.contains("x \\approx 3.141593"))
    }

    @Test
    fun `one over x equals zero reports no real roots`() {
        val s = StepSolver.solve("\\frac{1}{x} = 0")
        assertEquals(Kind.UNSUPPORTED, s.kind)
        assertTrue(s.message.contains("No real roots", ignoreCase = true))
    }

    @Test
    fun `rational root theorem finds exact quadratic roots after deflation`() {
        val s = StepSolver.solve("x^{3} - 6x^{2} + 11x - 6 = 0")
        assertEquals(Kind.SOLVE_POLYNOMIAL, s.kind)
        assertEquals(setOf("x = 1", "x = 2", "x = 3"), rootSet(s))
        assertTrue(s.steps.any { it.latex.contains("is a root") })
    }

    @Test
    fun `no plain English leaks into typeset output`() {
        val inputs = listOf(
            "x^{3} = 0",
            "(x - 1)^{3} = 0",
            "(x^{2} + 1)^{2} = 0",
            "x^{3} - 8 = 0",
            "x^{4} - 10x^{3} + 35x^{2} - 50x + 24 = 0",
            "x^{5} - 1 = 0",
            "x^{3} - x - 1 = 0",
            "x^{3} - 2x = 0",
            "x + 1 = x + 2",
            "x + 1 = x + 1",
            "x^{2} + 1 = 0",
            "x^{2} - 2 = 0"
        )
        val wordy = Regex("multiplicity|is a root|no solution|infinitely")
        val textGroup = Regex("\\\\text\\{[^}]*\\}")
        for (input in inputs) {
            val s = StepSolver.solve(input)
            val latex = buildString {
                append(s.resultLatex)
                s.steps.forEach { append(' ').append(it.latex) }
            }
            val stripped = textGroup.replace(latex, "")
            assertTrue("plain English leaked in output of $input: $stripped", !wordy.containsMatchIn(stripped))
        }
    }
}
