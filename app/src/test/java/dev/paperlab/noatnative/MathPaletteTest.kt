package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [MathPalette] entries: non-empty fields, balanced braces,
 * cursorBack in range, length under [MAX_MATH_CHARS], non-empty categories,
 * no duplicate (category, insertText). Pure Kotlin, no Android types.
 */
public class MathPaletteTest {

    @Test
    public fun entriesHaveNonEmptyPreviewAndInsert() {
        for (entry in MathPalette.all) {
            assertFalse("empty previewLatex in ${entry.category.displayName} (${entry.accessibilityLabel})",
                entry.previewLatex.isEmpty())
            assertFalse("empty insertText in ${entry.category.displayName} (${entry.accessibilityLabel})",
                entry.insertText.isEmpty())
        }
    }

    @Test
    public fun cursorBackWithinRange() {
        for (entry in MathPalette.all) {
            assertTrue("cursorBack out of range for ${entry.category.displayName} (${entry.accessibilityLabel}): " +
                "cursorBack=${entry.cursorBack}, length=${entry.insertText.length}",
                entry.cursorBack in 0..entry.insertText.length)
        }
    }

    @Test
    public fun insertTextShorterThanMaxMathChars() {
        for (entry in MathPalette.all) {
            assertTrue("insertText too long for ${entry.accessibilityLabel}: " +
                "length=${entry.insertText.length}, MAX_MATH_CHARS=$MAX_MATH_CHARS",
                entry.insertText.length < MAX_MATH_CHARS)
        }
    }

    @Test
    public fun bracesBalancedInInsertText() {
        for (entry in MathPalette.all) {
            assertTrue("unbalanced braces in ${entry.accessibilityLabel} (${entry.category.displayName}): " +
                entry.insertText, isBalanced(entry.insertText))
        }
    }

    @Test
    public fun bracesBalancedInPreviewLatex() {
        for (entry in MathPalette.all) {
            assertTrue("unbalanced braces in preview of ${entry.accessibilityLabel} (${entry.category.displayName}): " +
                entry.previewLatex, isBalanced(entry.previewLatex))
        }
    }

    @Test
    public fun categoriesNonEmpty() {
        for (cat in MathPaletteCategory.ordered) {
            val entries = MathPalette.entriesFor(cat)
            assertTrue("category ${cat.displayName} is empty", entries.isNotEmpty())
        }
    }

    @Test
    public fun noDuplicateCategoryInsertText() {
        val seen = mutableSetOf<Pair<MathPaletteCategory, String>>()
        val allKeys = MathPalette.all.map { it.category to it.insertText }
        for ((key, entry) in allKeys.zip(MathPalette.all)) {
            if (!seen.add(key)) {
                println("DBG DUPLICATE: $key label=${entry.accessibilityLabel}")
            }
        }
        assertTrue("duplicate (category, insertText) found", allKeys.toSet().size == allKeys.size)
    }

    @Test
    public fun totalCountMatchesDocumentedCount() {
        assertEquals(208, MathPalette.totalCount)
    }

    @Test
    public fun perCategoryCountsMatchDocumentation() {
        val counts = MathPalette.countsByCategory
        assertEquals(20, counts[MathPaletteCategory.NUMBERS] ?: -1)
        assertEquals(10, counts[MathPaletteCategory.ARITHMETIC] ?: -1)
        assertEquals(13, counts[MathPaletteCategory.FRACTIONS] ?: -1)
        assertEquals(13, counts[MathPaletteCategory.GEOMETRY] ?: -1)
        assertEquals(9, counts[MathPaletteCategory.ALGEBRA] ?: -1)
        assertEquals(17, counts[MathPaletteCategory.FUNCTIONS] ?: -1)
        assertEquals(12, counts[MathPaletteCategory.CALCULUS] ?: -1)
        assertEquals(13, counts[MathPaletteCategory.SETS_LOGIC] ?: -1)
        assertEquals(55, counts[MathPaletteCategory.GREEK] ?: -1)
        assertEquals(22, counts[MathPaletteCategory.ARROWS] ?: -1)
        assertEquals(8, counts[MathPaletteCategory.ACCENTS] ?: -1)
        assertEquals(4, counts[MathPaletteCategory.DELIMITERS] ?: -1)
        assertEquals(2, counts[MathPaletteCategory.BRACES] ?: -1)
        assertEquals(2, counts[MathPaletteCategory.OVERSUNDER] ?: -1)
        assertEquals(5, counts[MathPaletteCategory.MATRICES] ?: -1)
        assertEquals(3, counts[MathPaletteCategory.PROBABILITY] ?: -1)
    }

    private fun isBalanced(text: String): Boolean {
        var depth = 0
        for (ch in text) {
            if (ch == '{') depth++
            else if (ch == '}') {
                if (depth == 0) return false
                depth--
            }
        }
        return depth == 0
    }
}
