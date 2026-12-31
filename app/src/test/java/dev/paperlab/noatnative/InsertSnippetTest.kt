package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [insertSnippetPure]: caret placement via cursorBack and
 * selection wrapping into the first `{}` slot. Pure Kotlin, no Android types.
 */
public class InsertSnippetTest {

    @Test
    public fun insertAtCaretMovesCaretBackByCursorBack() {
        val (result, caret) = insertSnippetPure("a = ", 4, 4, 4, "\\frac{}{}", 3)
        assertEquals("a = \\frac{}{}", result)
        // caret inside the first braces (numerator): between '{' and '}'
        assertEquals(10, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun symbolPutsCaretAfterTheSymbol() {
        val (result, caret) = insertSnippetPure("", 0, 0, 0, "\\pi", 0)
        assertEquals("\\pi", result)
        assertEquals(result.length, caret)
    }

    @Test
    public fun sqrtPutsCaretInsideBraces() {
        val (result, caret) = insertSnippetPure("", 0, 0, 0, "\\sqrt{}", 1)
        assertEquals("\\sqrt{}", result)
        assertEquals(6, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun caretClampsToTextBoundaries() {
        val (result, caret) = insertSnippetPure("abc", -5, 0, 0, "\\pi", 0)
        assertEquals("\\piabc", result)
        assertEquals("\\pi".length, caret)

        val (result2, caret2) = insertSnippetPure("abc", 99, 3, 3, "\\pi", 0)
        assertEquals("abc\\pi", result2)
        assertEquals(3 + "\\pi".length, caret2)
    }

    @Test
    public fun selectionWrappedInFirstFractionSlot() {
        val (result, caret) = insertSnippetPure("xy", 2, 0, 2, "\\frac{}{}", 3)
        assertEquals("\\frac{xy}{}", result)
        // caret inside the first braces, just before the closing brace
        assertEquals(8, caret)
        assertEquals('y', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun selectionWrappedInFirstSqrtSlot() {
        val (result, caret) = insertSnippetPure("x^2", 3, 0, 3, "\\sqrt{}", 1)
        assertEquals("\\sqrt{x^2}", result)
        assertEquals(9, caret)
        assertEquals('2', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun selectionWithoutBraceSlotInsertsNormally() {
        val (result, caret) = insertSnippetPure("hello world", 5, 1, 4, "\\pi", 0)
        assertEquals("h\\pio world", result)
        assertEquals(4, caret)
    }

    @Test
    public fun emptySelectionBehavesLikeCaretInsert() {
        val (result1, caret1) = insertSnippetPure("x = ", 4, 4, 4, "\\frac{}{}", 3)
        val (result2, caret2) = insertSnippetPure("x = ", 4, 4, 4, "\\frac{}{}", 3)
        assertEquals(result1, result2)
        assertEquals(caret1, caret2)
    }

    @Test
    public fun cursorBackZeroPutsCaretAtEnd() {
        val (result, caret) = insertSnippetPure("a = ", 4, 4, 4, "\\pi", 0)
        assertEquals("a = \\pi", result)
        assertEquals(result.length, caret)
    }
}
