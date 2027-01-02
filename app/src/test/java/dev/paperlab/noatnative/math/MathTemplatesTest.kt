package dev.paperlab.noatnative.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [MathTemplates] (pure insert + cursor math, no Android types). */
public class MathTemplatesTest {

    private fun insertAt(text: String, caret: Int, template: MathTemplate): Pair<String, Int> {
        val clamped = caret.coerceIn(0, text.length)
        val newText = text.replaceRange(clamped, clamped, template.insertText)
        val newCaret = (clamped + template.insertText.length - template.cursorBack)
            .coerceIn(0, clamped + template.insertText.length)
        return newText to newCaret
    }

    @Test
    public fun fractionLeavesCaretInsideFirstBraces() {
        val t = MathTemplates.all.first { it.label == "\\frac{}{}" }
        val (result, caret) = insertAt("a = ", 4, t)
        assertEquals("a = \\frac{}{}", result)
        // caret inside the first braces: between '{' and '}' of the numerator.
        assertEquals(4 + t.insertText.length - t.cursorBack, caret)
        assertEquals(10, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun superscriptLeavesCaretInsideBraces() {
        val t = MathTemplates.all.first { it.label == "^{}" }
        val (result, caret) = insertAt("x", 1, t)
        assertEquals("x^{}", result)
        assertEquals(1 + t.insertText.length - t.cursorBack, caret)
        assertEquals(3, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun subscriptLeavesCaretInsideBraces() {
        val t = MathTemplates.all.first { it.label == "_{}" }
        val (result, caret) = insertAt("x", 1, t)
        assertEquals("x_{}", result)
        assertEquals(3, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun sqrtLeavesCaretInsideBraces() {
        val t = MathTemplates.all.first { it.label == "\\sqrt{}" }
        val (result, caret) = insertAt("", 0, t)
        assertEquals("\\sqrt{}", result)
        assertEquals(t.insertText.length - t.cursorBack, caret)
        assertEquals(6, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun sumPlacesCaretInFirstBraces() {
        val t = MathTemplates.all.first { it.label == "\\sum_{}^{}" }
        val (result, caret) = insertAt("", 0, t)
        assertEquals("\\sum_{}^{}", result)
        System.out.println("DBG3 sqrt cursorBack=" + t.cursorBack + " len=" + t.insertText.length + " caret=" + caret)
        assertEquals(t.insertText.length - t.cursorBack, caret)
        assertEquals(6, caret)
        assertEquals('{', result[caret - 1])
        assertEquals('}', result[caret])
    }

    @Test
    public fun leftRightPlacesCaretInsideParens() {
        val t = MathTemplates.all.first { it.label == "\\left( \\right)" }
        val (result, caret) = insertAt("", 0, t)
        assertEquals("\\left( \\right)", result)
        assertEquals(result.length - t.cursorBack, caret)
        assertEquals(6, caret)
        assertEquals('(', result[caret - 1])
        assertEquals(' ', result[caret])
    }

    @Test
    public fun symbolPutsCaretAfterTheSymbol() {
        val t = MathTemplates.all.first { it.label == "\\pi" }
        val (result, caret) = insertAt("", 0, t)
        assertEquals("\\pi", result)
        assertEquals(result.length, caret)
    }

    @Test
    public fun insertionRespectsExistingTextAndCaret() {
        val t = MathTemplates.all.first { it.label == "\\theta" }
        val (result, caret) = insertAt("x = ", 4, t)
        assertEquals("x = \\theta", result)
        assertEquals(10, caret)
    }

    @Test
    public fun caretClampsToTextBoundaries() {
        val t = MathTemplates.all.first { it.label == "\\pi" }
        var result = ""
        var caret = 0
        // Caret before the start inserts at 0.
        val p1 = insertAt("abc", -5, t)
        result = p1.first
        caret = p1.second
        assertEquals("\\piabc", result)
        assertEquals(t.insertText.length, caret)
        // Caret past the end inserts at the end.
        val p2 = insertAt("abc", 99, t)
        result = p2.first
        caret = p2.second
        assertEquals("abc\\pi", result)
        assertEquals(3 + t.insertText.length, caret)
    }

    @Test
    public fun cursorBackNeverExceedsInsertedLength() {
        for (t in MathTemplates.all) {
            assertTrue("cursorBack of ${t.label} in range", (t.cursorBack in 0..t.insertText.length))
            val (_, caret) = insertAt("", 0, t)
            assertEquals(t.insertText.length - t.cursorBack, caret)
        }
    }
}
