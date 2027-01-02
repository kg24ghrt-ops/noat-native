package dev.paperlab.noatnative.math.solver

/**
 * Recursive-descent parser for the LaTeX subset the app's math palette inserts.
 * Never throws for "expected" mistakes — it throws [ParseException], which the
 * public API catches and converts into an UNSUPPORTED solution.
 */
internal class LatexParser private constructor(private val tokens: List<Tok>) {

    private var pos = 0

    private fun peek(): Tok = tokens[pos]
    private fun next(): Tok = tokens[pos++]
    private fun expect(kind: TokKind, what: String): Tok {
        val t = peek()
        if (t.kind != kind) throw ParseException("expected $what, found '${t.text.ifEmpty { "end of input" }}'")
        return next()
    }

    /** Parses the whole token stream; trailing garbage is an error. */
    fun parseAll(): Expr {
        val e = parseExpr()
        if (peek().kind != TokKind.END) {
            throw ParseException("unexpected '${peek().text}'")
        }
        return e
    }

    private fun parseExpr(): Expr {
        var acc = parseTerm()
        while (true) {
            when (peek().kind) {
                TokKind.PLUS -> { next(); acc = Expr.Add(acc, parseTerm()) }
                TokKind.MINUS -> { next(); acc = Expr.Sub(acc, parseTerm()) }
                else -> return acc
            }
        }
    }

    private fun canStartFactor(k: TokKind): Boolean = when (k) {
        TokKind.NUMBER, TokKind.NAME, TokKind.COMMAND,
        TokKind.LPAREN, TokKind.LBRACKET, TokKind.LBRACE -> true
        else -> false
    }

    private fun parseTerm(): Expr {
        var acc = parseUnary()
        while (true) {
            when (peek().kind) {
                TokKind.STAR -> { next(); acc = Expr.Mul(acc, parseUnary()) }
                TokKind.SLASH -> { next(); acc = Expr.Div(acc, parseUnary()) }
                TokKind.COMMAND -> {
                    val cmd = peek().text
                    when {
                        cmd == "\\cdot" || cmd == "\\times" -> { next(); acc = Expr.Mul(acc, parseUnary()) }
                        cmd == "\\div" -> { next(); acc = Expr.Div(acc, parseUnary()) }
                        else -> acc = Expr.Mul(acc, parseUnary()) // \frac, \sqrt, functions as implicit factors
                    }
                }
                else -> {
                    if (canStartFactor(peek().kind)) { acc = Expr.Mul(acc, parseUnary()) } else return acc
                }
            }
        }
    }

    private fun parseUnary(): Expr {
        return when (peek().kind) {
            TokKind.MINUS -> { next(); Expr.Neg(parseUnary()) }
            TokKind.PLUS -> { next(); parseUnary() }
            else -> parsePower()
        }
    }

    private fun parsePower(): Expr {
        var base = parseSubscripts(parseAtom())
        while (peek().kind == TokKind.CARET) {
            next()
            val exp = parseExponent()
            base = Expr.Pow(base, exp)
            base = parseSubscripts(base)
        }
        return base
    }

    /** Subscripts are parsed and ignored (cosmetic noise for solving). */
    private fun parseSubscripts(e: Expr): Expr {
        var cur = e
        while (peek().kind == TokKind.UNDERSCORE) {
            next() // '_'
            skipSubscriptBody()
        }
        return cur
    }

    private fun skipSubscriptBody() {
        when (peek().kind) {
            TokKind.LBRACE -> { skipBalanced(TokKind.LBRACE, TokKind.RBRACE) }
            TokKind.NUMBER, TokKind.NAME -> { next() }
            TokKind.MINUS -> { next(); if (peek().kind == TokKind.NUMBER) next() }
            else -> { /* nothing sensible; ignore the marker */ }
        }
    }

    private fun skipBalanced(open: TokKind, close: TokKind) {
        expect(open, if (open == TokKind.LBRACE) "'{'" else "'['")
        var depth = 1
        while (depth > 0) {
            val t = next()
            when (t.kind) {
                open -> depth++
                close -> depth--
                TokKind.END -> throw ParseException("unterminated group")
                else -> Unit
            }
        }
    }

    private fun parseExponent(): Expr {
        // Signed exponent: x^{-2} or x^-2 or x^2
        val neg = peek().kind == TokKind.MINUS
        if (neg) next()
        var e = when (peek().kind) {
            TokKind.LBRACE -> parseBracedExpr()
            TokKind.NUMBER -> {
                val t = next()
                Expr.Num(Rational.ofDecimal(t.text) ?: throw ParseException("bad number '${t.text}'"))
            }
            TokKind.NAME -> nameExpr(next().text)
            TokKind.COMMAND -> { val t = next(); atomFromCommand(t.text.removePrefix("\\")) }
            else -> throw ParseException("expected exponent, found '${peek().text.ifEmpty { "end of input" }}'")
        }
        if (neg) e = Expr.Neg(e)
        // Allow chained sign inside braces handled above; braces already carry signs.
        if (peek().kind == TokKind.CARET) { /* left assoc handled by caller loop */ }
        return e
    }

    private fun parseBracedExpr(): Expr {
        expect(TokKind.LBRACE, "'{'")
        val e = parseExpr()
        expect(TokKind.RBRACE, "'}'")
        return e
    }

    /** Reads a mandatory group argument for \frac-like commands; falls back to one atom. */
    private fun parseGroupArg(): Expr {
        return if (peek().kind == TokKind.LBRACE) parseBracedExpr() else parsePower()
    }

    private fun nameExpr(name: String): Expr = when (name) {
        "e" -> Expr.Const(ConstKind.E)
        "pi" -> Expr.Const(ConstKind.PI)
        else -> Expr.Symbol(name)
    }

    private fun atomFromCommand(cmd: String): Expr {
        return when (cmd) {
            "frac", "dfrac", "tfrac" -> {
                val a = parseGroupArg(); val b = parseGroupArg()
                Expr.Div(a, b)
            }
            "sqrt" -> {
                var index = 2
                if (peek().kind == TokKind.LBRACKET) {
                    next()
                    val t = expect(TokKind.NUMBER, "root index")
                    index = t.text.toIntOrNull()?.takeIf { it >= 2 } ?: throw ParseException("bad root index '${t.text}'")
                    expect(TokKind.RBRACKET, "']'")
                }
                Expr.Sqrt(parseGroupArg(), index)
            }
            in FUNC_NAMES -> {
                val arg = if (peek().kind == TokKind.LPAREN) {
                    next(); val e = parseExpr(); expect(TokKind.RPAREN, "')'"); e
                } else {
                    var a = parseUnary()
                    // \sin 2x parses as \sin(2x): a number bound to the immediate factor
                    // extends the argument; a symbol argument stands alone (\sin x = sin(x)).
                    while (a is Expr.Num && canStartFactor(peek().kind)) {
                        a = Expr.Mul(a, parseUnary())
                    }
                    a
                }
                Expr.Func(cmd, arg)
            }
            "pi" -> Expr.Const(ConstKind.PI)
            "pm" -> throw ParseException("\\pm is not supported")
            "infty" -> throw ParseException("\\infty is not supported")
            "left", "right" -> throw ParseException("unexpected '\\$cmd'")
            else -> throw ParseException("unknown command '\\$cmd'")
        }
    }

    private fun parseAtom(): Expr {
        val t = peek()
        return when (t.kind) {
            TokKind.NUMBER -> { next(); Expr.Num(Rational.ofDecimal(t.text) ?: throw ParseException("bad number '${t.text}'")) }
            TokKind.NAME -> { next(); nameExpr(t.text) }
            TokKind.COMMAND -> { next(); atomFromCommand(t.text.removePrefix("\\")) }
            TokKind.LPAREN -> { next(); val e = parseExpr(); expect(TokKind.RPAREN, "')'"); e }
            TokKind.LBRACKET -> { next(); val e = parseExpr(); expect(TokKind.RBRACKET, "']'"); e }
            TokKind.LBRACE -> parseBracedExpr()
            TokKind.BAR -> { next(); val e = parseExpr(); expect(TokKind.BAR, "closing '|'"); Expr.Abs(e) }
            TokKind.MINUS -> { next(); Expr.Neg(parseAtom()) } // shouldn't normally hit; defensive
            else -> throw ParseException("expected a value, found '${t.text.ifEmpty { "end of input" }}'")
        }
    }

    companion object {
        private val FUNC_NAMES = setOf("sin", "cos", "tan", "ln", "log", "exp")

        /** Parses a standalone expression string; throws [ParseException] on failure. */
        fun parseExpression(s: String): Expr {
            val p = LatexParser(LatexLexer.tokenize(s))
            return p.parseAll()
        }

        /**
         * Splits [s] at its single top-level '=' (caller must have checked [countTopLevelEquals] == 1).
         * Returns the lhs and rhs substrings, or null if the '=' cannot be located.
         */
        fun splitAtTopLevelEquals(s: String): Pair<String, String>? {
            var depth = 0
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\') {
                    var j = i + 1
                    if (j < s.length && (s[j] == '{' || s[j] == '}')) { i = j + 1; continue }
                    while (j < s.length && s[j].isLetter()) j++
                    i = j
                    continue
                }
                when (c) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> depth--
                    '=' -> if (depth == 0) return s.substring(0, i) to s.substring(i + 1)
                }
                i++
            }
            return null
        }

        /** Count of top-level '=' signs (0, 1, or more). */
        fun countTopLevelEquals(s: String): Int {
            var depth = 0
            var count = 0
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\') {
                    var j = i + 1
                    if (j < s.length && (s[j] == '{' || s[j] == '}')) { i = j + 1; continue }
                    while (j < s.length && s[j].isLetter()) j++
                    i = j
                    continue
                }
                when (c) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> depth--
                    '=' -> if (depth == 0) count++
                }
                i++
            }
            return count
        }
    }
}
