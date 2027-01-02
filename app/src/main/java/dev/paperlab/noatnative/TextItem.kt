package dev.paperlab.noatnative


import dev.paperlab.noatnative.math.MATH_SIZE_PT
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathLayout
/**
 * The kind of a [TextItem]: ordinary typed text, or a math item whose [text]
 * is LaTeX source typeset by the math library through [MathEngine].
 */
enum class ItemKind {
    TEXT,
    MATH
}

/**
 * One typed item on the page, in page space (B5 PDF points).
 *
 * Identity-based equality on purpose (like [FinishedStrokeGeometry]): a text
 * item is a unique retained object, so erase/replace operations work by
 * object identity and two items with equal content never collide. This is
 * deliberately NOT a data class.
 *
 * [kind] distinguishes typed text ([ItemKind.TEXT]) from math ([ItemKind.MATH]
 * — its [text] is LaTeX source). The retained layout is computed ONCE when the
 * item is committed or loaded and kept here: wrapped lines ([layout]) for
 * text, the typeset formula box ([mathLayout]) for math. No bitmap caches:
 * only the retained ranges, bounds and the typeset box.
 */
class TextItem(
    /** The full text, including any `\n` line breaks (LaTeX source for math). */
    val text: String,
    /** Left edge of the text block (page units). */
    val x: Float,
    /** Ruled line the first text line sits on; see [baselineY]. */
    val lineIndex: Int,
    /** [ItemKind.TEXT] for typed text, [ItemKind.MATH] for LaTeX source. */
    val kind: ItemKind = ItemKind.TEXT
) {
    /**
     * Retained wrapped-line layout (per-line page-space bounds plus a total
     * bounds). Computed once at commit or load; null only while an item is
     * being built (drafts are laid out before they are shown). Set for text
     * items only.
     */
    var layout: TextLayout? = null

    /**
     * Retained typeset math layout (formula box at [MATH_SIZE_PT]). Computed
     * once at commit or load (after the math engine is ready); null only while
     * an item is being built. Set for math items only. Math items never wrap:
     * the box is drawn at [x] with its baseline on [baselineY](lineIndex) and
     * is clipped by the sheet if it is wider than the page.
     */
    var mathLayout: MathLayout? = null
}

/**
 * Axis-aligned bounds in page space as plain Floats (no Android types, so
 * text geometry stays unit-testable on a plain JVM).
 */
data class TextBounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float)

/**
 * One wrapped line of a [TextItem]: the half-open character range
 * `[start, end)` within the item text (trailing line breaks already trimmed)
 * and its page-space bounds (baseline-based, from the retained layout).
 */
data class TextLine(val start: Int, val end: Int, val bounds: TextBounds)

/**
 * Retained wrap layout of a [TextItem], computed once at commit or load:
 * one [TextLine] per wrapped line (each sitting exactly on its own ruled
 * line) plus the union of all line bounds. Pure Kotlin.
 */
class TextLayout(
    val lines: List<TextLine>,
    val totalBounds: TextBounds
)