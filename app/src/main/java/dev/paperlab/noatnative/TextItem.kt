package dev.paperlab.noatnative

/**
 * One typed text item on the page, in page space (B5 PDF points).
 *
 * Identity-based equality on purpose (like [FinishedStrokeGeometry]): a text
 * item is a unique retained object, so erase/replace operations work by
 * object identity and two items with equal content never collide. This is
 * deliberately NOT a data class.
 *
 * The wrapped-line layout is computed ONCE when the item is committed or
 * loaded (see [TextLayoutEngine] on the Android side) and retained here.
 * No bitmap caches: only the retained line ranges and bounds.
 */
class TextItem(
    /** The full text, including any `\n` line breaks. */
    val text: String,
    /** Left edge of the text block (page units). */
    val x: Float,
    /** Ruled line the first text line sits on; see [baselineY]. */
    val lineIndex: Int
) {
    /**
     * Retained wrapped-line layout (per-line page-space bounds plus a total
     * bounds). Computed once at commit or load; null only while an item is
     * being built (drafts are laid out before they are shown).
     */
    var layout: TextLayout? = null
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