package dev.paperlab.noatnative.math

/**
 * Greek palette entries: lower case, upper case, and variant forms. All 55
 * commands are verified in jlatexmath-android v0.2.0.
 */
object MathPaletteGreek {
    val entries: List<MathPaletteEntry> = listOf(
        // Lower case
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\alpha", "\\alpha", 0, "alpha"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\beta", "\\beta", 0, "beta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\gamma", "\\gamma", 0, "gamma"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\delta", "\\delta", 0, "delta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\epsilon", "\\epsilon", 0, "epsilon"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\zeta", "\\zeta", 0, "zeta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\eta", "\\eta", 0, "eta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\theta", "\\theta", 0, "theta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\iota", "\\iota", 0, "iota"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\kappa", "\\kappa", 0, "kappa"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\lambda", "\\lambda", 0, "lambda"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\mu", "\\mu", 0, "mu"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\nu", "\\nu", 0, "nu"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\xi", "\\xi", 0, "xi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\omicron", "\\omicron", 0, "omicron"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\pi", "\\pi", 0, "pi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\rho", "\\rho", 0, "rho"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\sigma", "\\sigma", 0, "sigma"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\tau", "\\tau", 0, "tau"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\upsilon", "\\upsilon", 0, "upsilon"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\phi", "\\phi", 0, "phi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\chi", "\\chi", 0, "chi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\psi", "\\psi", 0, "psi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\omega", "\\omega", 0, "omega"),
        // Upper case
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Alpha", "\\Alpha", 0, "Alpha"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Beta", "\\Beta", 0, "Beta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Gamma", "\\Gamma", 0, "Gamma"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Delta", "\\Delta", 0, "Delta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Epsilon", "\\Epsilon", 0, "Epsilon"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Zeta", "\\Zeta", 0, "Zeta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Eta", "\\Eta", 0, "Eta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Theta", "\\Theta", 0, "Theta"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Iota", "\\Iota", 0, "Iota"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Kappa", "\\Kappa", 0, "Kappa"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Lambda", "\\Lambda", 0, "Lambda"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Mu", "\\Mu", 0, "Mu"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Nu", "\\Nu", 0, "Nu"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Xi", "\\Xi", 0, "Xi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Omicron", "\\Omicron", 0, "Omicron"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Pi", "\\Pi", 0, "Pi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Rho", "\\Rho", 0, "Rho"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Sigma", "\\Sigma", 0, "Sigma"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Tau", "\\Tau", 0, "Tau"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Upsilon", "\\Upsilon", 0, "Upsilon"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Phi", "\\Phi", 0, "Phi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Chi", "\\Chi", 0, "Chi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Psi", "\\Psi", 0, "Psi"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\Omega", "\\Omega", 0, "Omega"),
        // Variants
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varepsilon", "\\varepsilon", 0, "epsilon variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\vartheta", "\\vartheta", 0, "theta variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varpi", "\\varpi", 0, "pi variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varrho", "\\varrho", 0, "rho variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varsigma", "\\varsigma", 0, "sigma variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varphi", "\\varphi", 0, "phi variant"),
        MathPaletteEntry(MathPaletteCategory.GREEK, "\\varkappa", "\\varkappa", 0, "kappa variant")
    )
}

/**
 * Arrows palette entries.
 */
object MathPaletteArrows {
    val entries: List<MathPaletteEntry> = listOf(
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\to", "\\to", 0, "to"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\rightarrow", "\\rightarrow", 0, "right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\leftarrow", "\\leftarrow", 0, "left arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\leftrightarrow", "\\leftrightarrow", 0, "left right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Rightarrow", "\\Rightarrow", 0, "right double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Leftarrow", "\\Leftarrow", 0, "left double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Leftrightarrow", "\\Leftrightarrow", 0, "left right double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\mapsto", "\\mapsto", 0, "maps to"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\longmapsto", "\\longmapsto", 0, "long maps to"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\longrightarrow", "\\longrightarrow", 0, "long right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\longleftarrow", "\\longleftarrow", 0, "long left arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\longleftrightarrow", "\\longleftrightarrow", 0, "long left right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\uparrow", "\\uparrow", 0, "up arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\downarrow", "\\downarrow", 0, "down arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Uparrow", "\\Uparrow", 0, "up double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Downarrow", "\\Downarrow", 0, "down double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\Updownarrow", "\\Updownarrow", 0, "up down double arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\hookrightarrow", "\\hookrightarrow", 0, "hook right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\hookleftarrow", "\\hookleftarrow", 0, "hook left arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\twoheadrightarrow", "\\twoheadrightarrow", 0, "two head right arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\twoheadleftarrow", "\\twoheadleftarrow", 0, "two head left arrow"),
        MathPaletteEntry(MathPaletteCategory.ARROWS, "\\rightleftharpoons", "\\rightleftharpoons", 0, "right left harpoons")
    )
}
