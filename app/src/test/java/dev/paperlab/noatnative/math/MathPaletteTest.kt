package dev.paperlab.noatnative.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.paperlab.noatnative.MAX_MATH_CHARS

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

    @Test
    public fun noStrayHlineOrTimesLiteral() {
        // "hline" and "times" must only appear as LaTeX commands (\hline, \times),
        // never as literal text left over from a mis-escaped row break.
        val known = setOf("hline", "times")
        for (entry in MathPalette.all) {
            for ((label, text) in listOf("preview" to entry.previewLatex, "insert" to entry.insertText)) {
                // A "\\" row break immediately followed by a letter run equal to a known
                // command name means the command backslash was swallowed (e.g. "\\times"
                // is a row break + literal "times", not the \times command).
                var i = 0
                while (i < text.length - 1) {
                    if (text[i] == '\\' && text[i + 1] == '\\') {
                        var j = i + 2
                        while (j < text.length && Character.isLetter(text[j])) {
                            j++
                        }
                        val word = text.substring(i + 2, j)
                        if (word in known) {
                            assertFalse(
                                "row break followed by literal '$word' in $label of " +
                                    "${entry.category.displayName} (${entry.accessibilityLabel}): $text",
                                false
                            )
                        }
                        i = j
                    } else {
                        i++
                    }
                }
                // Also reject the bare words appearing anywhere not preceded by a backslash.
                for (word in known) {
                    var idx = text.indexOf(word)
                    while (idx >= 0) {
                        val precededByBackslash = idx > 0 && text[idx - 1] == '\\'
                        assertFalse(
                            "literal '$word' outside a command in $label of " +
                                "${entry.category.displayName} (${entry.accessibilityLabel}): $text",
                            !precededByBackslash
                        )
                        idx = text.indexOf(word, idx + word.length)
                    }
                }
            }
        }
    }

    @Test
    public fun environmentInsertMatchesPreview() {
        // For every entry whose preview uses a \begin{...\end{...} environment,
        // the insert text uses the same environment names and the same counts of
        // "\\" row breaks and "\hline" rules as the preview.
        val envRegex = Regex("\\\\begin\\{(\\w+)\\}")
        for (entry in MathPalette.all) {
            val previewEnvs = envRegex.findAll(entry.previewLatex).map { it.groupValues[1] }.toList()
            if (previewEnvs.isEmpty()) continue
            val insertEnvs = envRegex.findAll(entry.insertText).map { it.groupValues[1] }.toList()
            assertEquals(
                "environment names differ in ${entry.accessibilityLabel}",
                previewEnvs.sorted(), insertEnvs.sorted()
            )
            assertEquals(
                "\\\\ row break count differs in ${entry.accessibilityLabel}",
                countRowBreaks(entry.previewLatex), countRowBreaks(entry.insertText)
            )
            assertEquals(
                "\\\\hline count differs in ${entry.accessibilityLabel}",
                countOccurrences(entry.previewLatex, "\\hline"), countOccurrences(entry.insertText, "\\hline")
            )
        }
    }

    @Test
    public fun columnInsertMirrorsPreviewStructure() {
        val arith = MathPalette.entriesFor(MathPaletteCategory.ARITHMETIC)
        val addition = arith.first { it.accessibilityLabel == "column addition" }
        val subtraction = arith.first { it.accessibilityLabel == "column subtraction" }
        val multiplication = arith.first { it.accessibilityLabel == "column multiplication" }

        // The decoded insertText must mirror the preview structure: two rows,
        // then a rule, then the result.
        assertEquals(
            "\\begin{array}{r}{}\\\\+{}\\\\\\hline{}\\end{array}",
            addition.insertText
        )
        assertEquals(
            "\\begin{array}{r}{}\\\\-{}\\\\\\hline{}\\end{array}",
            subtraction.insertText
        )
        assertEquals(
            "\\begin{array}{r}{}\\\\\\times{}\\\\\\hline{}\\end{array}",
            multiplication.insertText
        )

        // The caret lands between the braces of the first {}.
        for (entry in listOf(addition, subtraction, multiplication)) {
            val (result, caret) = insertSnippetPure("", 0, 0, 0, entry.insertText, entry.cursorBack)
            assertEquals(
                "caret not between the braces of the first {} in ${entry.accessibilityLabel}",
                '{', result[caret - 1]
            )
            assertEquals(
                "caret not between the braces of the first {} in ${entry.accessibilityLabel}",
                '}', result[caret]
            )
        }

        // For every entry whose preview uses a \begin{...\end{...} environment,
        // the structural token sequence (row breaks, \hline rules, \begin /\end)
        // of insertText mirrors previewLatex.
        for (entry in MathPalette.all) {
            if (!entry.previewLatex.contains("\\begin")) continue
            assertEquals(
                "structure of insertText does not mirror preview in " +
                    "${entry.category.displayName} (${entry.accessibilityLabel})",
                structureTokens(entry.previewLatex),
                structureTokens(entry.insertText)
            )
        }
    }

    /**
     * Tokenizes a decoded LaTeX string: a backslash followed by a backslash is
     * one row-break token; a backslash followed by letters is one command token.
     * Returns only the structural tokens (row breaks, \hline, \begin, \end) that
     * describe the rows/rule layout — other commands such as \times or \frac
     * describe content, not the layout.
     */
    private fun structureTokens(text: String): List<String> {
        val tokens = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] != '\\') { i++; continue }
            if (i + 1 < text.length && text[i + 1] == '\\') {
                tokens.add("\\\\"); i += 2; continue
            }
            var j = i + 1
            while (j < text.length && Character.isLetter(text[j])) j++
            if (j > i + 1) {
                val cmd = text.substring(i, j)
                if (cmd == "\\hline" || cmd == "\\begin" || cmd == "\\end") {
                    tokens.add(cmd)
                }
                i = j
            } else {
                i++
            }
        }
        return tokens
    }

    private fun countRowBreaks(text: String): Int {
        var count = 0
        var i = 0
        while (i < text.length - 1) {
            if (text[i] == '\\' && text[i + 1] == '\\') {
                count++
                i += 2
            } else {
                i++
            }
        }
        return count
    }

    private fun countOccurrences(text: String, word: String): Int {
        var count = 0
        var idx = 0
        while (true) {
            idx = text.indexOf(word, idx)
            if (idx < 0) break
            count++
            idx += word.length
        }
        return count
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
