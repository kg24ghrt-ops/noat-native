package dev.paperlab.noatnative.math

/**
 * Numbers (K-2) palette entries. Every command below is verified against
 * jlatexmath-android v0.2.0 (see docs/MATH_CAPABILITIES.md and
 * app/src/test/resources/verified_commands.txt).
 */
object MathPaletteNumbers {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "+", "+", 0, "plus"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "-", "-", 0, "minus"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\times", "\\times", 0, "times"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\div", "\\div", 0, "divide"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "=", "=", 0, "equals"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "<", "<", 0, "less than"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, ">", ">", 0, "greater than"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\le", "\\le", 0, "less than or equal"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\ge", "\\ge", 0, "greater than or equal"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\ne", "\\ne", 0, "not equal"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\square", "\\square", 0, "empty box"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\frac{1}{2}", "\\frac{1}{2}", 0, "one half"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\frac{1}{4}", "\\frac{1}{4}", 0, "one quarter"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\frac{3}{4}", "\\frac{3}{4}", 0, "three quarters"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\cdot", "\\cdot", 0, "dot"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\textpercent", "\\textpercent", 0, "percent"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\euro", "\\euro", 0, "euro"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\yen", "\\yen", 0, "yen"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\textdollar", "\\textdollar", 0, "dollar"),
        MathPaletteEntry(MathPaletteCategory.NUMBERS, "\\text{cm}", "\\text{}", 1, "text units")
    )
}

/**
 * Arithmetic (3-5) palette entries: column arithmetic, long division,
 * mixed numbers, decimals, powers.
 */
object MathPaletteArithmetic {
    val entries: List<MathPaletteEntry> = listOf(
        // Column addition: preview shows a worked example, insert is a template
        // with the numbers replaced by {} slots.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "\\begin{array}{r}12\\\\+34\\\\\\hline46\\end{array}",
            "\\begin{array}{r}{}\\\\+{}\\\\\\hline{}\\end{array}",
            27,
            "column addition"
        ),
        // Column subtraction.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "\\begin{array}{r}54\\\\-23\\\\\\hline31\\end{array}",
            "\\begin{array}{r}{}\\\\-{}\\\\\\hline{}\\end{array}",
            27,
            "column subtraction"
        ),
        // Column multiplication: preview shows a worked example, insert is a template
        // with the numbers replaced by {} slots. The insert mirrors the preview
        // structure: two rows then a rule then the result.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "\\begin{array}{r}12\\\\\\times 3\\\\\\hline36\\end{array}",
            "\\begin{array}{r}{}\\\\\\times{}\\\\\\hline{}\\end{array}",
            32,
            "column multiplication"
        ),
        // Long division: \longdiv{divisor}{dividend}.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "\\longdiv{3}{15}",
            "\\longdiv{}{}",
            1,
            "long division"
        ),
        // Mixed number: 1 \frac{1}{2}.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "1\\frac{1}{2}",
            "1\\frac{}{}",
            1,
            "mixed number"
        ),
        // Decimal point.
        MathPaletteEntry(MathPaletteCategory.ARITHMETIC, ".", ".", 0, "decimal point"),
        // Repeating decimal: 0.\overline{3}.
        MathPaletteEntry(
            MathPaletteCategory.ARITHMETIC,
            "0.\\overline{3}",
            "0.\\overline{}",
            1,
            "repeating decimal"
        ),
        // Approximately equal.
        MathPaletteEntry(MathPaletteCategory.ARITHMETIC, "\\approx", "\\approx", 0, "approximately"),
        // Power / superscript.
        MathPaletteEntry(MathPaletteCategory.ARITHMETIC, "x^{2}", "^{}", 1, "superscript"),
        // Square.
        MathPaletteEntry(MathPaletteCategory.ARITHMETIC, "x^{2}", "^{2}", 0, "square")
    )
}
