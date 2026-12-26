package dev.kosuke.mantissa.core

/**
 * Recursive-descent parser for mathematical expressions, relations, and systems.
 */
object Parser {
    const val MAX_MATRIX_ROWS: Int = 200
    const val MAX_MATRIX_COLUMNS: Int = 10

    /**
     * How deeply brackets, functions, roots, signs and exponents may sit inside one another, and how many operators one chain
     * of sums, products or factorials may have. Reading and working out a formula recurse along both, and far enough beyond
     * them the stack of a background thread runs out. No formula written by hand comes near either; a long list of data goes
     * to a statistics function, whose arguments are not chained.
     */
    const val MAXIMUM_NESTING: Int = 48
    const val MAXIMUM_CHAIN: Int = 1000

    fun parse(text: String): Statement {
        val tokens = Lexer.tokenize(text)
        if (tokens.isEmpty()) {
            throw ParseException(ParseError(ParseErrorReason.Empty, 0))
        }
        return Instance(tokens, text.length).parseStatement()
    }

    private class Instance(
        private val tokens: List<PositionedToken>,
        private val endOffset: Int,
    ) {
        private var index = 0
        private var barDepth = 0
        private var nesting = 0

        private val current: PositionedToken?
            get() = if (index < tokens.size) tokens[index] else null

        private val currentOffset: Int
            get() = current?.offset ?: endOffset

        private fun advance() {
            index += 1
        }

        private fun consume(token: Token): Boolean {
            if (current?.token == token) {
                advance()
                return true
            }
            return false
        }

        private fun unexpected(): ParseException {
            val positioned = current
                ?: return ParseException(ParseError(ParseErrorReason.UnexpectedEnd, endOffset))
            return ParseException(ParseError(ParseErrorReason.UnexpectedToken(positioned.token.text), positioned.offset))
        }

        fun parseStatement(): Statement {
            val parts = mutableListOf(parseRelation())
            while (consume(Token.Separator) || consume(Token.Comma)) {
                if (current == null) break
                parts.add(parseRelation())
            }
            if (current != null) throw unexpected()
            return if (parts.size == 1) parts[0] else Statement.System(parts)
        }

        private fun parseRelation(): Statement {
            val first = parseExpression()
            val links = mutableListOf<RelationLink>()
            while (true) {
                val op = (current?.token as? Token.Relation)?.op ?: break
                advance()
                links.add(RelationLink(op, parseExpression()))
            }
            return if (links.isEmpty()) {
                Statement.Expression(first)
            } else {
                Statement.Relation(RelationChain(first, links))
            }
        }

        private fun parseExpression(): Syntax {
            var left = parseTerm()
            var operators = 0
            while (true) {
                limit(operators++, MAXIMUM_CHAIN)
                left = when {
                    consume(Token.Plus) -> Syntax.Binary(BinaryOperator.Add, left, parseTerm())
                    consume(Token.Minus) -> Syntax.Binary(BinaryOperator.Subtract, left, parseTerm())
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Syntax {
            var left = parseUnary()
            var operators = 0
            while (true) {
                limit(operators++, MAXIMUM_CHAIN)
                if (consume(Token.Star)) {
                    left = Syntax.Binary(BinaryOperator.Multiply, left, parseUnary())
                } else if (consume(Token.Slash)) {
                    left = Syntax.Binary(BinaryOperator.Divide, left, parseUnary())
                } else {
                    val next = current
                    if (next != null && startsPrimary(next.token)) {
                        if (next.token is Token.Number && index > 0 && tokens[index - 1].token is Token.Number) {
                            throw unexpected()
                        }
                        left = Syntax.Binary(BinaryOperator.Multiply, left, parsePower())
                    } else {
                        return left
                    }
                }
            }
        }

        private fun startsPrimary(token: Token): Boolean = when (token) {
            is Token.Number,
            is Token.Letter,
            is Token.Constant,
            is Token.Function,
            Token.LeftParen,
            is Token.Radical,
            Token.Infinity -> true
            Token.Bar -> barDepth == 0
            else -> false
        }

        /** One level further down the recursion, and back again when [body] is done. */
        private inline fun <T> descending(body: () -> T): T {
            limit(++nesting, MAXIMUM_NESTING)
            try {
                return body()
            } finally {
                nesting -= 1
            }
        }

        private fun limit(count: Int, maximum: Int) {
            if (count > maximum) throw ParseException(ParseError(ParseErrorReason.TooDeep, currentOffset))
        }

        private fun parseUnary(): Syntax {
            val negative = consume(Token.Minus)
            if (!negative && !consume(Token.Plus)) return parsePower()
            val operand = descending { parseUnary() }
            return if (negative) Syntax.Negate(operand) else operand
        }

        private fun parsePower(): Syntax {
            val base = parsePostfix()
            if (!consume(Token.Caret)) return base
            return Syntax.Binary(BinaryOperator.Power, base, parseExponent())
        }

        private fun parseExponent(): Syntax = descending {
            when {
                consume(Token.Minus) -> Syntax.Negate(parseExponent())
                consume(Token.Plus) -> parseExponent()
                else -> parsePower()
            }
        }

        private fun parsePostfix(): Syntax {
            var value = parsePrimary()
            var operators = 0
            while (true) {
                limit(operators++, MAXIMUM_CHAIN)
                value = when {
                    consume(Token.Bang) -> Syntax.Postfix(PostfixOperator.Factorial, value)
                    consume(Token.Percent) -> Syntax.Postfix(PostfixOperator.Percent, value)
                    consume(Token.Degree) -> Syntax.Postfix(PostfixOperator.Degree, value)
                    else -> return value
                }
            }
        }

        private fun parsePrimary(): Syntax = descending { primary() }

        private fun primary(): Syntax {
            val positioned = current ?: throw unexpected()
            return when (val token = positioned.token) {
                is Token.Number -> {
                    advance()
                    Syntax.Number(token.value)
                }
                is Token.Letter -> {
                    advance()
                    Syntax.Symbol(token.name)
                }
                is Token.Constant -> {
                    advance()
                    Syntax.Constant(token.constant)
                }
                Token.Infinity -> {
                    advance()
                    Syntax.Infinity
                }
                Token.LeftParen -> {
                    if (positioned.isBracket) {
                        parseMatrix()?.let { return it }
                    }
                    advance()
                    val inner = parseExpression()
                    if (!consume(Token.RightParen)) {
                        throw ParseException(ParseError(ParseErrorReason.MissingClosingParenthesis, currentOffset))
                    }
                    inner
                }
                Token.Bar -> {
                    advance()
                    barDepth += 1
                    val inner = try {
                        parseExpression()
                    } finally {
                        barDepth -= 1
                    }
                    if (!consume(Token.Bar)) {
                        throw ParseException(ParseError(ParseErrorReason.MissingClosingBar, currentOffset))
                    }
                    Syntax.Call(FunctionName.Abs, listOf(inner))
                }
                is Token.Radical -> {
                    advance()
                    val operand = parseRadicalOperand()
                    Syntax.Radical(
                        index = if (token.index == 2) null else Syntax.Number(Rational(token.index)),
                        radicand = operand,
                    )
                }
                is Token.Function -> {
                    advance()
                    parseCall(token.function, positioned.offset)
                }
                else -> throw unexpected()
            }
        }

        private fun parseMatrix(): Syntax? {
            val start = index
            val savedDepth = barDepth
            fun opensBracket(positioned: PositionedToken?): Boolean =
                positioned?.token == Token.LeftParen && positioned.isBracket

            if (!opensBracket(current) || index + 1 >= tokens.size || !opensBracket(tokens[index + 1])) {
                return null
            }

            fun fail(): Syntax? {
                index = start
                barDepth = savedDepth
                return null
            }

            advance()
            val rows = mutableListOf<List<Syntax>>()
            do {
                if (!opensBracket(current)) return fail()
                advance()
                val cells = mutableListOf<Syntax>()
                do {
                    val cell = try {
                        parseExpression()
                    } catch (_: ParseException) {
                        return fail()
                    }
                    cells.add(cell)
                } while (consume(Token.Comma))
                if (!consume(Token.RightParen)) return fail()
                rows.add(cells)
            } while (consume(Token.Comma))

            if (!consume(Token.RightParen) ||
                rows.size > MAX_MATRIX_ROWS ||
                rows.any { it.size != rows[0].size } ||
                rows[0].size > MAX_MATRIX_COLUMNS
            ) {
                return fail()
            }
            return Syntax.Matrix(rows)
        }

        private fun parseRadicalOperand(): Syntax {
            if (!consume(Token.Minus)) return parsePostfix()
            return descending { Syntax.Negate(parseRadicalOperand()) }
        }

        private fun parseCall(function: FunctionName, offset: Int): Syntax {
            val arguments = mutableListOf<Syntax>()
            if (consume(Token.LeftParen)) {
                if (current?.token != Token.RightParen) {
                    do {
                        arguments.add(parseExpression())
                    } while (consume(Token.Comma))
                }
                if (!consume(Token.RightParen)) {
                    throw ParseException(ParseError(ParseErrorReason.MissingClosingParenthesis, currentOffset))
                }
            } else {
                arguments.add(parseUnary())
            }
            if (!function.arities.contains(arguments.size)) {
                val range = function.arities
                val expected = if (range.first == range.last) "${range.first}" else "${range.first} or ${range.last}"
                throw ParseException(
                    ParseError(ParseErrorReason.WrongArgumentCount(function.rawName, expected), offset),
                )
            }
            return Syntax.Call(function, arguments)
        }
    }
}
