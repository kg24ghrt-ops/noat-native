package dev.paperlab.noatnative.math

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Reads [verified_commands.txt] and fails if any backslash command used in any
 * palette entry (previewLatex or insertText) is not listed. Pure JVM test.
 */
public class VerifiedCommandsTest {

    @Test
    public fun allEntryCommandsAreVerified() {
        val verified = loadVerifiedCommands()
        assertTrue("verified_commands.txt is empty", verified.isNotEmpty())

        var checked = 0
        for (entry in MathPalette.all) {
            for (cmd in extractCommands(entry.previewLatex)) {
                checked++
                assertTrue("preview command \\\\$cmd not verified (${entry.category.displayName}: ${entry.accessibilityLabel})",
                    verified.contains(cmd))
            }
            for (cmd in extractCommands(entry.insertText)) {
                checked++
                assertTrue("insert command \\\\$cmd not verified (${entry.category.displayName}: ${entry.accessibilityLabel})",
                    verified.contains(cmd))
            }
        }
        println("DBG verified commands checked: $checked unique commands across all entries")
    }

    /** Loads the flat verified command list from test resources. */
    private fun loadVerifiedCommands(): Set<String> {
        val commands = mutableSetOf<String>()
        val stream = javaClass.getResourceAsStream("/verified_commands.txt")
            ?: error("verified_commands.txt not found on test classpath")
        BufferedReader(java.io.InputStreamReader(stream)).use { reader ->
            reader.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) commands.add(trimmed)
            }
        }
        return commands
    }

    /** Extracts backslash command names (letter sequences after `\`) from LaTeX source. */
    private fun extractCommands(latex: String): Set<String> {
        val commands = mutableSetOf<String>()
        var i = 0
        while (i < latex.length) {
            if (latex[i] == '\\') {
                i++
                val start = i
                while (i < latex.length && Character.isLetter(latex[i])) {
                    i++
                }
                if (i > start) {
                    commands.add(latex.substring(start, i))
                }
            } else {
                i++
            }
        }
        return commands
    }
}
