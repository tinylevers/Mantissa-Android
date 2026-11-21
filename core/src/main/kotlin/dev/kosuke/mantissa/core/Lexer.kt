package dev.kosuke.mantissa.core

internal sealed class Token {
    data class Number(val value: Rational) : Token()
    data class Letter(val name: String) : Token()
    data class Constant(val constant: MathConstant) : Token()
    data class Function(val function: FunctionName) : Token()
    data object Plus : Token()
    data object Minus : Token()
    data object Star : Token()
    data object Slash : Token()
    data object Caret : Token()
    data object Bang : Token()
    data object Percent : Token()
    data object Degree : Token()
    data object LeftParen : Token()
    data object RightParen : Token()
    data object Bar : Token()
    data object Comma : Token()
    data object Separator : Token()
    data class Relation(val op: RelationOperator) : Token()
    data class Radical(val index: Int) : Token()
    data object Infinity : Token()

    val text: String
        get() = when (this) {
            is Number -> BigDecimal.fromRational(value, 20).toString()
            is Letter -> name
            is Constant -> constant.symbol
            is Function -> function.rawName
            Plus -> "+"
            Minus -> "-"
            Star -> "×"
            Slash -> "/"
            Caret -> "^"
            Bang -> "!"
            Percent -> "%"
            Degree -> "°"
            LeftParen -> "("
            RightParen -> ")"
            Bar -> "|"
            Comma -> ","
            Separator -> ";"
            is Relation -> when (op) {
                RelationOperator.Equal -> "="
                RelationOperator.NotEqual -> "≠"
                RelationOperator.Less -> "<"
                RelationOperator.LessOrEqual -> "≤"
                RelationOperator.Greater -> ">"
                RelationOperator.GreaterOrEqual -> "≥"
            }
            is Radical -> when (index) {
                2 -> "√"
                3 -> "∛"
                else -> "∜"
            }
            Infinity -> "∞"
        }
}

internal data class PositionedToken(
    val token: Token,
    val offset: Int,
    val isBracket: Boolean = false,
)

/**
 * Turns text into tokens, normalizing full-width characters, Unicode operators, superscript exponents,
 * and splitting runs of letters into function names, constants, and single-letter variables.
 */
internal object Lexer {
    private val superscripts: Map<Char, Char> = mapOf(
        '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9', '⁻' to '-',
    )

    fun tokenize(text: String): List<PositionedToken> {
        val characters = CharArray(text.length) { normalized(text[it]) }
        val tokens = ArrayList<PositionedToken>()
        var index = 0

        fun peek(offset: Int = 0): Char? =
            if (index + offset < characters.size) characters[index + offset] else null

        fun add(token: Token, offset: Int, bracket: Boolean = false) {
            tokens.add(PositionedToken(token = token, offset = offset, isBracket = bracket))
        }

        while (true) {
            val character = peek() ?: break
            val start = index
            if (character == '\n') {
                add(Token.Separator, start)
                index += 1
            } else if (character.isWhitespace()) {
                index += 1
            } else if (character.isAsciiDigit() || (character == '.' && peek(1)?.isAsciiDigit() == true)) {
                val (value, nextIndex) = scanNumber(characters, index, start)
                index = nextIndex
                add(Token.Number(value), start)
            } else if (superscripts.containsKey(character)) {
                add(Token.Caret, start)
                val negative = superscripts[character] == '-'
                if (negative) index += 1
                val digits = StringBuilder()
                while (true) {
                    val next = peek() ?: break
                    val digit = superscripts[next] ?: break
                    if (digit == '-') break
                    digits.append(digit)
                    index += 1
                }
                val digitText = digits.toString()
                val value = if (digitText.isNotEmpty()) Rational.parseDecimal(digitText) else null
                if (value == null) {
                    throw ParseException(ParseError(ParseErrorReason.InvalidNumber(digitText), start))
                }
                if (negative) {
                    for (token in listOf(Token.LeftParen, Token.Minus, Token.Number(value), Token.RightParen)) {
                        add(token, start)
                    }
                } else {
                    add(Token.Number(value), start)
                }
            } else if (character == '∫') {
                // Handle integral and summation signs before isLetter() because JVM classifies 'Σ' as a letter.
                add(Token.Function(FunctionName.Int_), start)
                index += 1
            } else if (character == 'Σ' || character == '∑') {
                add(Token.Function(FunctionName.Sum), start)
                index += 1
            } else if (character.isLetter()) {
                index = scanLetters(characters, index, tokens)
            } else {
                index += 1
                when (character) {
                    '+' -> add(Token.Plus, start)
                    '-' -> add(Token.Minus, start)
                    '*' -> add(Token.Star, start)
                    '/' -> add(Token.Slash, start)
                    '^' -> add(Token.Caret, start)
                    '!' -> if (peek() == '=') {
                        index += 1
                        add(Token.Relation(RelationOperator.NotEqual), start)
                    } else {
                        add(Token.Bang, start)
                    }
                    '%' -> add(Token.Percent, start)
                    '°' -> add(Token.Degree, start)
                    '(' -> add(Token.LeftParen, start)
                    '[', '{' -> add(Token.LeftParen, start, bracket = true)
                    ')' -> add(Token.RightParen, start)
                    ']', '}' -> add(Token.RightParen, start, bracket = true)
                    '|' -> add(Token.Bar, start)
                    ',' -> add(Token.Comma, start)
                    ';' -> add(Token.Separator, start)
                    '=' -> {
                        if (peek() == '=') index += 1
                        add(Token.Relation(RelationOperator.Equal), start)
                    }
                    '≠' -> add(Token.Relation(RelationOperator.NotEqual), start)
                    '<', '>' -> {
                        val orEqual = peek() == '='
                        if (orEqual) index += 1
                        val op = if (character == '<') {
                            if (orEqual) RelationOperator.LessOrEqual else RelationOperator.Less
                        } else {
                            if (orEqual) RelationOperator.GreaterOrEqual else RelationOperator.Greater
                        }
                        add(Token.Relation(op), start)
                    }
                    '≤' -> add(Token.Relation(RelationOperator.LessOrEqual), start)
                    '≥' -> add(Token.Relation(RelationOperator.GreaterOrEqual), start)
                    '√' -> add(Token.Radical(2), start)
                    '∛' -> add(Token.Radical(3), start)
                    '∜' -> add(Token.Radical(4), start)
                    '∞' -> add(Token.Infinity, start)
                    else -> throw ParseException(ParseError(ParseErrorReason.UnexpectedCharacter(character), start))
                }
            }
        }
        return tokens
    }

    private fun scanNumber(characters: CharArray, startIndex: Int, start: Int): Pair<Rational, Int> {
        var index = startIndex
        val text = StringBuilder()
        while (index < characters.size && characters[index].isAsciiDigit()) {
            text.append(characters[index])
            index += 1
        }
        if (index < characters.size && characters[index] == '.') {
            text.append('.')
            index += 1
            while (index < characters.size && characters[index].isAsciiDigit()) {
                text.append(characters[index])
                index += 1
            }
        }
        if (index < characters.size && (characters[index] == 'E' || characters[index] == 'ᴇ')) {
            var lookahead = index + 1
            val exponent = StringBuilder("E")
            if (lookahead < characters.size && (characters[lookahead] == '+' || characters[lookahead] == '-')) {
                exponent.append(characters[lookahead])
                lookahead += 1
            }
            if (lookahead < characters.size && characters[lookahead].isAsciiDigit()) {
                while (lookahead < characters.size && characters[lookahead].isAsciiDigit()) {
                    exponent.append(characters[lookahead])
                    lookahead += 1
                }
                text.append(exponent)
                index = lookahead
            }
        }
        val raw = text.toString()
        val value = Rational.parseDecimal(raw)
            ?: throw ParseException(ParseError(ParseErrorReason.InvalidNumber(raw), start))
        return value to index
    }

    private fun scanLetters(
        characters: CharArray,
        startIndex: Int,
        tokens: MutableList<PositionedToken>,
    ): Int {
        var end = startIndex
        while (end < characters.size && characters[end].isLetter() &&
            characters[end] != 'Σ' && characters[end] != '∑' && characters[end] != '∫'
        ) {
            end += 1
        }
        val run = String(characters, startIndex, end - startIndex)
        val opensCall = end < characters.size && characters[end] == '('
        var position = 0
        while (position < run.length) {
            val offset = startIndex + position
            val rest = run.substring(position)
            val match = FunctionName.spellings.firstOrNull { (spelling, function) ->
                rest.startsWith(spelling) && (!function.needsParenthesis || (opensCall && rest.length == spelling.length))
            }
            if (match != null) {
                tokens.add(PositionedToken(Token.Function(match.second), offset))
                position += match.first.length
            } else if (rest.startsWith("pi")) {
                tokens.add(PositionedToken(Token.Constant(MathConstant.Pi), offset))
                position += 2
            } else {
                val letter = rest[0]
                val token = when (letter) {
                    'π' -> Token.Constant(MathConstant.Pi)
                    'e' -> Token.Constant(MathConstant.E)
                    'i' -> Token.Constant(MathConstant.I)
                    else -> Token.Letter(letter.toString())
                }
                tokens.add(PositionedToken(token, offset))
                position += 1
            }
        }
        return end
    }

    private fun normalized(character: Char): Char = when (character) {
        '×', '·', '⋅', '∙', '✕' -> '*'
        '÷', '∕', '⁄' -> '/'
        '−', '–', '—', '‐', '‑', 'ー' -> '-'
        '\u3000' -> ' '
        '＾' -> '^'
        else -> {
            val code = character.code
            if (code in 0xFF01..0xFF5E) (code - 0xFEE0).toChar() else character
        }
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
