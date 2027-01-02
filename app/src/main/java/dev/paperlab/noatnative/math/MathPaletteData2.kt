package dev.paperlab.noatnative.math

/**
 * Fractions and ratio (6-8) palette entries.
 */
object MathPaletteFractions {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "\\frac{a}{b}",
            "\\frac{}{}",
            3,
            "fraction"
        ),
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "\\dfrac{a}{b}",
            "\\dfrac{}{}",
            3,
            "display fraction"
        ),
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "a:b",
            ":",
            0,
            "ratio"
        ),
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "\\sqrt{x}",
            "\\sqrt{}",
            1,
            "square root"
        ),
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "x_{1}",
            "_{}",
            1,
            "subscript"
        ),
        MathPaletteEntry(
            MathPaletteCategory.FRACTIONS,
            "|x|",
            "\\vert",
            0,
            "absolute value"
        ),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\pm", "\\pm", 0, "plus minus"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\mathbb{N}", "\\mathbb{N}", 0, "natural numbers"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\mathbb{Z}", "\\mathbb{Z}", 0, "integers"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\mathbb{Q}", "\\mathbb{Q}", 0, "rational numbers"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\mathbb{R}", "\\mathbb{R}", 0, "real numbers"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "\\mathbb{C}", "\\mathbb{C}", 0, "complex numbers"),
        MathPaletteEntry(MathPaletteCategory.FRACTIONS, "x=5", "x=5", 0, "simple equation")
    )
}

/**
 * Geometry palette entries: angles, shapes, vectors, formula starters.
 */
object MathPaletteGeometry {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "\\angle ABC", "\\angle", 0, "angle"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "\\triangle ABC", "\\triangle", 0, "triangle"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "AB \\perp CD", "\\perp", 0, "perpendicular"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "AB \\parallel CD", "\\parallel", 0, "parallel"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "\\cong", "\\cong", 0, "congruent"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "\\sim", "\\sim", 0, "similar"),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "90^\\circ", "\\degree", 0, "degree"),
        MathPaletteEntry(
            MathPaletteCategory.GEOMETRY,
            "\\widehat{AB}",
            "\\widehat{}",
            1,
            "arc"
        ),
        MathPaletteEntry(
            MathPaletteCategory.GEOMETRY,
            "\\overrightarrow{AB}",
            "\\overrightarrow{}",
            1,
            "vector"
        ),
        MathPaletteEntry(MathPaletteCategory.GEOMETRY, "\\pi", "\\pi", 0, "pi"),
        MathPaletteEntry(
            MathPaletteCategory.GEOMETRY,
            "A=\\pi r^{2}",
            "A=\\pi r^{2}",
            0,
            "area of circle"
        ),
        MathPaletteEntry(
            MathPaletteCategory.GEOMETRY,
            "C=2\\pi r",
            "C=2\\pi r",
            0,
            "circumference"
        ),
        MathPaletteEntry(
            MathPaletteCategory.GEOMETRY,
            "a^{2}+b^{2}=c^{2}",
            "a^{2}+b^{2}=c^{2}",
            0,
            "Pythagoras"
        )
    )
}
