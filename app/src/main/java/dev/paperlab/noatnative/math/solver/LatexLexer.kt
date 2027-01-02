package dev.paperlab.noatnative.math.solver

/** Lexical tokens for the LaTeX subset the app's math palette inserts. */
internal enum class TokKind {
    NUMBER,      // 2, 2.5, .5
    NAME,        // identifier: single or multi letter (letters only, no digits)
    COMMAND,     // \frac, \sqrt, \sin, \cdot, ... (letters only after backslash)
    PLUS, MINUS, STAR, SLASH, CARET, UNDERSCORE,
    LPAREN, RPAREN, LBRACKET, RBRACKET, LBRACE, RBRACE,
    EQUALS, BAR,        // |x| absolute value
    COMMA,
    END
}

internal data class Tok(val kind: TokKind, val text: String, val pos: Int) {
    override fun toString(): String = "$kind($text)@$pos"
}

/** Thrown for malformed input; caught at the API boundary and turned into UNSUPPORTED. */
internal class ParseException(message: String) : Exception(message)

internal object LatexLexer {

    private val SINGLE = mapOf(
        '+' to TokKind.PLUS, '-' to TokKind.MINUS, '*' to TokKind.STAR, '/' to TokKind.SLASH,
        '^' to TokKind.CARET, '_' to TokKind.UNDERSCORE,
        '(' to TokKind.LPAREN, ')' to TokKind.RPAREN,
        '[' to TokKind.LBRACKET, ']' to TokKind.RBRACKET,
        '{' to TokKind.LBRACE, '}' to TokKind.RBRACE,
        '=' to TokKind.EQUALS, '|' to TokKind.BAR, ',' to TokKind.COMMA
    )

    fun tokenize(raw: String): List<Tok> {
        // Be forgiving about Unicode punctuation the palette or keyboard may insert.
        val s = raw.replace('−', '-').replace('–', '-').replace('×', '*').replace('÷', '/')
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                // Strip \left and \right (keep the inner delimiter).
                s.startsWith("\\left", i) && (i + 5 >= s.length || !s[i + 5].isLetter()) -> i += 5
                s.startsWith("\\right", i) && (i + 6 >= s.length || !s[i + 6].isLetter()) -> i += 6
                c == '\\' -> {
                    val start = i
                    var j = i + 1
                    // \{ and \} act as grouping braces.
                    if (j < s.length && (s[j] == '{' || s[j] == '}')) {
                        out += Tok(if (s[j] == '{') TokKind.LBRACE else TokKind.RBRACE, s.substring(i, j + 1), i)
                        i = j + 1
                        continue
                    }
                    if (j >= s.length || !s[j].isLetter()) {
                        throw ParseException("unsupported command at position $i")
                    }
                    while (j < s.length && s[j].isLetter()) j++
                    out += Tok(TokKind.COMMAND, s.substring(i, j), start)
                    i = j
                }
                c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit()) -> {
                    val start = i
                    var seenDot = false
                    while (i < s.length) {
                        val d = s[i]
                        if (d.isDigit()) i++
                        else if (d == '.' && !seenDot) { seenDot = true; i++ }
                        else break
                    }
                    out += Tok(TokKind.NUMBER, s.substring(start, i), start)
                }
                c.isLetter() -> {
                    val start = i
                    while (i < s.length && s[i].isLetter()) i++
                    out += Tok(TokKind.NAME, s.substring(start, i), start)
                }
                SINGLE.containsKey(c) -> { out += Tok(SINGLE.getValue(c), c.toString(), i); i++ }
                else -> throw ParseException("unexpected character '$c' at position $i")
            }
        }
        out += Tok(TokKind.END, "", s.length)
        return out
    }
}
