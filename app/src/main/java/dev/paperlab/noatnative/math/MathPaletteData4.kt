package dev.paperlab.noatnative.math

/**
 * Calculus palette entries: integrals, sums, products, limits,
 * derivatives, partials, nabla, infinity.
 */
object MathPaletteCalculus {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\int", "\\int", 0, "integral"),
        MathPaletteEntry(
            MathPaletteCategory.CALCULUS,
            "\\int_{a}^{b}",
            "\\int_{}^{}",
            4,
            "definite integral"
        ),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\iint", "\\iint", 0, "double integral"),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\iiint", "\\iiint", 0, "triple integral"),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\oint", "\\oint", 0, "closed integral"),
        MathPaletteEntry(
            MathPaletteCategory.CALCULUS,
            "\\sum_{i=1}^{n}",
            "\\sum_{}^{}",
            4,
            "sum"
        ),
        MathPaletteEntry(
            MathPaletteCategory.CALCULUS,
            "\\prod_{i=1}^{n}",
            "\\prod_{}^{}",
            4,
            "product"
        ),
        MathPaletteEntry(
            MathPaletteCategory.CALCULUS,
            "\\lim_{x\\to\\infty}",
            "\\lim_{}",
            1,
            "limit"
        ),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\frac{d}{dx}", "\\frac{d}{dx}", 0, "derivative"),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\partial", "\\partial", 0, "partial derivative"),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\nabla", "\\nabla", 0, "nabla"),
        MathPaletteEntry(MathPaletteCategory.CALCULUS, "\\infty", "\\infty", 0, "infinity")
    )
}

/**
 * Sets and logic palette entries.
 */
object MathPaletteSetsLogic {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\cup", "\\cup", 0, "union"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\cap", "\\cap", 0, "intersection"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\subset", "\\subset", 0, "subset"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\subseteq", "\\subseteq", 0, "subset or equal"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\in", "\\in", 0, "element of"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\notin", "\\notin", 0, "not element of"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\emptyset", "\\emptyset", 0, "empty set"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\forall", "\\forall", 0, "for all"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\exists", "\\exists", 0, "exists"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\implies", "\\implies", 0, "implies"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\iff", "\\iff", 0, "iff"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\lnot", "\\lnot", 0, "not"),
        MathPaletteEntry(MathPaletteCategory.SETS_LOGIC, "\\therefore", "\\therefore", 0, "therefore")
    )
}
