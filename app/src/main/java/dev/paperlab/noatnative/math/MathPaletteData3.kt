package dev.paperlab.noatnative.math

/**
 * Algebra palette entries: systems, sequences, factorial, floor/ceiling, mod.
 */
object MathPaletteAlgebra {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.ALGEBRA,
            "\\begin{cases}{} \\\\ {} \\end{cases}",
            "\\begin{cases}{} \\\\ {} \\end{cases}",
            0,
            "system (cases)"
        ),
        MathPaletteEntry(
            MathPaletteCategory.ALGEBRA,
            "\\begin{aligned}{} \\\\ {} \\end{aligned}",
            "\\begin{aligned}{} \\\\ {} \\end{aligned}",
            0,
            "aligned"
        ),
        MathPaletteEntry(MathPaletteCategory.ALGEBRA, "a_{n}", "a_{}", 1, "sequence term"),
        MathPaletteEntry(MathPaletteCategory.ALGEBRA, "n!", "!", 0, "factorial"),
        MathPaletteEntry(MathPaletteCategory.ALGEBRA, "\\lfloor x \\rfloor", "\\lfloor", 0, "floor"),
        MathPaletteEntry(MathPaletteCategory.ALGEBRA, "\\lceil x \\rceil", "\\lceil", 0, "ceiling"),
        MathPaletteEntry(
            MathPaletteCategory.ALGEBRA,
            "a \\pmod b",
            "\\pmod{}",
            1,
            "mod"
        ),
        MathPaletteEntry(
            MathPaletteCategory.ALGEBRA,
            "\\operatorname{lcm}",
            "\\operatorname{}",
            1,
            "lcm"
        ),
        MathPaletteEntry(MathPaletteCategory.ALGEBRA, "f(x)", "f(x)", 0, "f of x")
    )
}

/**
 * Functions palette entries: trig, inverse trig, hyperbolic, log/ln/exp,
 * min/max, gcd, f(x).
 */
object MathPaletteFunctions {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\sin", "\\sin", 0, "sine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\cos", "\\cos", 0, "cosine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\tan", "\\tan", 0, "tangent"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\arcsin", "\\arcsin", 0, "arcsine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\arccos", "\\arccos", 0, "arccosine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\arctan", "\\arctan", 0, "arctangent"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\sinh", "\\sinh", 0, "hyperbolic sine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\cosh", "\\cosh", 0, "hyperbolic cosine"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\tanh", "\\tanh", 0, "hyperbolic tangent"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\log", "\\log", 0, "logarithm"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\ln", "\\ln", 0, "natural log"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\exp", "\\exp", 0, "exponential"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\min", "\\min", 0, "minimum"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\max", "\\max", 0, "maximum"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "\\gcd", "\\gcd", 0, "greatest common divisor"),
        MathPaletteEntry(MathPaletteCategory.FUNCTIONS, "f(x)", "f(x)", 0, "f of x"),
        MathPaletteEntry(
            MathPaletteCategory.FUNCTIONS,
            "\\operatorname{f}",
            "\\operatorname{}",
            1,
            "operator"
        )
    )
}
