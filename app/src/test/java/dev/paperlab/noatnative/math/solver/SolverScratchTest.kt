package dev.paperlab.noatnative.math.solver

import org.junit.Test

class SolverScratchTest {
    private fun show(input: String) {
        val s = StepSolver.solve(input)
        println("=== $input")
        println("kind=${s.kind} result=${s.resultLatex} msg=${s.message}")
        s.steps.forEachIndexed { i, st -> println("  ${i + 1}. ${st.description}  ||  ${st.latex}") }
    }

    @Test
    fun scratch() {
        listOf(
            "2 + 3 * 4",
            "\\frac{1}{2} + \\frac{1}{3}",
            "2 \\frac{1}{2} + 1",
            "\\sin 2x",
            "\\sin x + 1",
            "(x - 1)^{3} = 0",
            "x^{3} = 0",
            "(x^{2} + 1)^{2} = 0",
            "x^{3} - 8 = 0",
            "x^{3} = 8",
            "x^{3} - 6x^{2} + 11x - 6 = 0",
            "x^{5} - 1 = 0",
            "x^{4} - 10x^{3} + 35x^{2} - 50x + 24 = 0",
            "\\tan(x) = 0",
            "\\frac{1}{x} = 0",
            "\\cos(x) = x",
            "e^{x} = x^{2}",
            "\\frac{d}{dx} x^{3}",
            "\\frac{d}{dx} x \\cdot \\sin(x)",
            "\\frac{d}{dx} \\ln(x)",
            "\\frac{d}{dx} (x^{2} + 3x + 2)",
            "x + y = 3",
            "2x + 3 = 7",
            "0.5x + 1 = 2",
            "\\frac{x}{3} + 1 = 2",
            "x^{2} + 2x + 5 = 0",
            "x^{2} - 4x + 4 = 0",
            "3x + 2 = 3x + 2",
            "3x + 2 = 3x + 5",
            "2 + 3 = 5",
            "2 + 3 = 6",
            "\\sqrt{16} + 1",
            "\\sqrt[3]{27}",
            "2^{10}",
            "2^{0.5}",
            "|3 - 10|",
            "\\pi",
            "\\frac{d}{dx} (x \\cdot \\sin x)",
            "velocity + velocity",
            "x_1 + x_1",
            "\\frac{x}{2} + \\frac{x}{3}",
            "x^{2} \\cdot x^{3}",
            "2 \\cdot 3x",
            "x^{2} + 2x^{2} + 3x + 1",
            "10 \\div 2"
        ).forEach(::show)
    }
}
