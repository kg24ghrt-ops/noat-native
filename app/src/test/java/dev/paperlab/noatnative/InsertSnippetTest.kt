package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import dev.paperlab.noatnative.math.insertSnippetPure
import dev.paperlab.noatnative.math.insertSnippetPureWithRange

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

    // --- SnippetResult.insertedText consistency: applying
    //   (replaceStart, replaceEnd, insertedText) to the original text
    //   must equal newText in every case. ---

    @Test
    public fun insertedTextAtEndEqualsNewText() {
        val res = insertSnippetPureWithRange("hello", 5, 5, 5, "\\pi", 0)
        val applied = "hello".replaceRange(res.replaceStart, res.replaceEnd, res.insertedText)
        assertEquals("insertedText at end must reproduce newText", res.newText, applied)
    }

    @Test
    public fun insertedTextInMiddleEqualsNewText() {
        val res = insertSnippetPureWithRange("abxy", 2, 2, 2, "\\pi", 0)
        val applied = "abxy".replaceRange(res.replaceStart, res.replaceEnd, res.insertedText)
        assertEquals("insertedText in middle must reproduce newText", res.newText, applied)
    }

    @Test
    public fun insertedTextWithSelectionEqualsNewText() {
        val res = insertSnippetPureWithRange("ab[cd]ef", 4, 2, 6, "\\pi", 0)
        val applied = "ab[cd]ef".replaceRange(res.replaceStart, res.replaceEnd, res.insertedText)
        assertEquals("insertedText with selection must reproduce newText", res.newText, applied)
    }

    @Test
    public fun insertedTextWrappedSelectionEqualsNewText() {
        // With a selection and a template with {}, the selection is wrapped
        // into the first {} slot.
        val res = insertSnippetPureWithRange("ab[cd]ef", 4, 2, 6, "\\frac{}{}", 3)
        val applied = "ab[cd]ef".replaceRange(res.replaceStart, res.replaceEnd, res.insertedText)
        assertEquals("wrapped insertedText must reproduce newText", res.newText, applied)
    }

    // --- Structural backspace: backspaceEmptySlot(text, caret) ---

    @Test
    public fun backspaceEmptySlotDeletesBraces() {
        // "a {} b": caret between '{' (index 2) and '}' (index 3) => caret=3
        val (result, caret) = backspaceEmptySlot("a {} b", 3)!!
        assertEquals("a  b", result)
        assertEquals(2, caret)
    }

    @Test
    public fun backspaceEmptySlotAtStart() {
        val (result, caret) = backspaceEmptySlot("{} ab", 1)!!
        assertEquals(" ab", result)
        assertEquals(0, caret)
    }

    @Test
    public fun backspaceEmptySlotAtEnd() {
        // "ab {}": caret between '{' (index 3) and '}' (index 4) => caret=4
        val (result, caret) = backspaceEmptySlot("ab {}", 4)!!
        assertEquals("ab ", result)
        assertEquals(3, caret)
    }

    @Test
    public fun backspaceEmptySlotNonEmptyBracesReturnsNull() {
        // "{x}" is not an empty slot: the char after caret is 'x', not '}'.
        assertNull("non-empty braces must return null", backspaceEmptySlot("{x}", 1))
    }

    @Test
    public fun backspaceEmptySlotNoOpenBraceReturnsNull() {
        assertNull("char before is not '{'", backspaceEmptySlot("a} b", 1))
    }

    @Test
    public fun backspaceEmptySlotNoCloseBraceReturnsNull() {
        assertNull("char after is not '}'", backspaceEmptySlot("a {b", 2))
    }

    @Test
    public fun backspaceEmptySlotAtBoundariesReturnsNull() {
        assertNull("caret at 0", backspaceEmptySlot("{}", 0))
        assertNull("caret at end", backspaceEmptySlot("{}", 2))
    }

    @Test
    public fun backspaceEmptySlotEmptyStringReturnsNull() {
        assertNull("empty text", backspaceEmptySlot("", 0))
    }
}
