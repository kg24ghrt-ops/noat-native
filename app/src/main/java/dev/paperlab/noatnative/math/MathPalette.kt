package dev.paperlab.noatnative.math

/**
 * The complete math palette: all entries grouped by category. Every entry's
 * commands are verified against jlatexmath-android v0.2.0
 * (docs/MATH_CAPABILITIES.md, app/src/test/resources/verified_commands.txt).
 */
object MathPalette {

    private val allEntries: List<MathPaletteEntry> =
        MathPaletteNumbers.entries +
            MathPaletteArithmetic.entries +
            MathPaletteFractions.entries +
            MathPaletteGeometry.entries +
            MathPaletteAlgebra.entries +
            MathPaletteFunctions.entries +
            MathPaletteCalculus.entries +
            MathPaletteSetsLogic.entries +
            MathPaletteGreek.entries +
            MathPaletteArrows.entries +
            MathPaletteAccents.entries +
            MathPaletteDelimiters.entries +
            MathPaletteBraces.entries +
            MathPaletteOversUnder.entries +
            MathPaletteMatrices.entries +
            MathPaletteProbability.entries

    /** All entries, in category order. */
    val all: List<MathPaletteEntry> = allEntries

    /** Entries for [category], in their defined order. */
    fun entriesFor(category: MathPaletteCategory): List<MathPaletteEntry> =
        allEntries.filter { it.category == category }

    /** The number of entries per category. */
    val countsByCategory: Map<MathPaletteCategory, Int>
        get() = allEntries.groupBy { it.category }.mapValues { it.value.size }

    /** Total number of entries. */
    val totalCount: Int = allEntries.size

    init {
        require(totalCount == countsByCategory.values.sum()) { "entry count mismatch" }
    }
}
