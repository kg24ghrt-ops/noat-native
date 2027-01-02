package dev.paperlab.noatnative.math

/**
 * Accents palette entries: hat, bar, tilde, vec, dot, ddot, wide hat,
 * wide tilde.
 */
object MathPaletteAccents {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\hat{x}", "\\hat{}", 1, "hat"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\bar{x}", "\\bar{}", 1, "bar"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\tilde{x}", "\\tilde{}", 1, "tilde"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\vec{x}", "\\vec{}", 1, "vector"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\dot{x}", "\\dot{}", 1, "dot"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\ddot{x}", "\\ddot{}", 1, "double dot"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\widehat{x}", "\\widehat{}", 1, "wide hat"),
        MathPaletteEntry(MathPaletteCategory.ACCENTS, "\\widetilde{x}", "\\widetilde{}", 1, "wide tilde")
    )
}

/**
 * Auto-sized delimiters: \left \right with parentheses, brackets, braces,
 * angle brackets.
 */
object MathPaletteDelimiters {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.DELIMITERS,
            "\\left( x \\right)",
            "\\left( \\right)",
            8,
            "parentheses"
        ),
        MathPaletteEntry(
            MathPaletteCategory.DELIMITERS,
            "\\left[ x \\right]",
            "\\left[ \\right]",
            8,
            "brackets"
        ),
        MathPaletteEntry(
            MathPaletteCategory.DELIMITERS,
            "\\left\\{ x \\right\\}",
            "\\left\\{ \\right\\}",
            8,
            "braces"
        ),
        MathPaletteEntry(
            MathPaletteCategory.DELIMITERS,
            "\\left\\langle x \\right\\rangle",
            "\\left\\langle \\right\\rangle",
            8,
            "angle brackets"
        )
    )
}

/**
 * Over/under braces.
 */
object MathPaletteBraces {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.BRACES,
            "\\overbrace{x}",
            "\\overbrace{}",
            1,
            "over brace"
        ),
        MathPaletteEntry(
            MathPaletteCategory.BRACES,
            "\\underbrace{x}",
            "\\underbrace{}",
            1,
            "under brace"
        )
    )
}

/**
 * \overset / \underset entries.
 */
object MathPaletteOversUnder {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.OVERSUNDER,
            "\\overset{a}{b}",
            "\\overset{}{}",
            3,
            "overset"
        ),
        MathPaletteEntry(
            MathPaletteCategory.OVERSUNDER,
            "\\underset{a}{b}",
            "\\underset{}{}",
            3,
            "underset"
        )
    )
}

/**
 * Matrices and determinants: all verified matrix environments.
 */
object MathPaletteMatrices {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.MATRICES,
            "\\begin{matrix} a & b \\\\ c & d \\end{matrix}",
            "\\begin{matrix} & \\\\ & \\end{matrix}",
            0,
            "matrix"
        ),
        MathPaletteEntry(
            MathPaletteCategory.MATRICES,
            "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}",
            "\\begin{pmatrix} & \\\\ & \\end{pmatrix}",
            0,
            "parenthesized matrix"
        ),
        MathPaletteEntry(
            MathPaletteCategory.MATRICES,
            "\\begin{bmatrix} a & b \\\\ c & d \\end{bmatrix}",
            "\\begin{bmatrix} & \\\\ & \\end{bmatrix}",
            0,
            "bracketed matrix"
        ),
        MathPaletteEntry(
            MathPaletteCategory.MATRICES,
            "\\begin{vmatrix} a & b \\\\ c & d \\end{vmatrix}",
            "\\begin{vmatrix} & \\\\ & \\end{vmatrix}",
            0,
            "determinant"
        ),
        MathPaletteEntry(
            MathPaletteCategory.MATRICES,
            "\\begin{smallmatrix} a & b \\\\ c & d \\end{smallmatrix}",
            "\\begin{smallmatrix} & \\\\ & \\end{smallmatrix}",
            0,
            "small matrix"
        )
    )
}

/**
 * Probability and statistics: binomial coefficient, probability, mean bar.
 */
object MathPaletteProbability {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.PROBABILITY,
            "\\binom{n}{k}",
            "\\binom{}{}",
            3,
            "binomial coefficient"
        ),
        MathPaletteEntry(MathPaletteCategory.PROBABILITY, "\\Pr", "\\Pr", 0, "probability"),
        MathPaletteEntry(MathPaletteCategory.PROBABILITY, "\\bar{x}", "\\bar{}", 1, "mean bar")
    )
}
