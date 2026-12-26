package dev.kosuke.mantissa.core

/**
 * A small strict pull reader for the JSON that histories and formulas are kept in. No tree is built on the way, so that a large
 * history costs only what is made from it. Every method throws [IllegalArgumentException] on anything that is not the JSON it
 * expects.
 */
class JsonReader(private val text: String) {
    private var depth = 0

    /** Where the next read starts; setting it goes back to a value that was skipped. */
    var position: Int = 0

    /** The next character that is not white space, or `\u0000` at the end. */
    fun peek(): Char {
        while (position < text.length && text[position].let { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) {
            position += 1
        }
        return if (position < text.length) text[position] else '\u0000'
    }

    fun expectEnd() {
        peek()
        require(position == text.length) { "Unexpected trailing content at index $position" }
    }

    private fun expect(character: Char) {
        require(peek() == character) { "Expected '$character' at index $position" }
        position += 1
    }

    private fun consume(character: Char): Boolean {
        if (peek() != character) return false
        position += 1
        return true
    }

    private fun <T> nested(open: Char, body: () -> T): T {
        expect(open)
        require(++depth <= MAXIMUM_DEPTH) { "JSON nesting exceeds $MAXIMUM_DEPTH" }
        val result = body()
        depth -= 1
        return result
    }

    /** Reads an object, giving each key to [body], which reads its value. A key that comes twice is refused. */
    fun readObject(body: (key: String) -> Unit) = nested('{') {
        if (consume('}')) return@nested
        val seen = HashSet<String>()
        while (true) {
            val key = readString()
            require(seen.add(key)) { "Duplicate key '$key' at index $position" }
            expect(':')
            body(key)
            if (consume('}')) return@nested
            expect(',')
        }
    }

    /** Reads an array, taking each element with [element]. */
    fun <T> readList(element: () -> T): List<T> = nested('[') {
        val result = ArrayList<T>()
        if (!consume(']')) {
            while (true) {
                result.add(element())
                if (consume(']')) break
                expect(',')
            }
        }
        result
    }

    fun readString(): String {
        expect('"')
        val result = StringBuilder()
        while (position < text.length) {
            val character = text[position++]
            if (character == '"') return result.toString()
            if (character != '\\') {
                require(character.code >= 0x20) { "Unescaped control character at index ${position - 1}" }
                result.append(character)
                continue
            }
            require(position < text.length) { "Unterminated escape at index $position" }
            when (val escape = text[position++]) {
                '"', '\\', '/' -> result.append(escape)
                'b' -> result.append('\b')
                'f' -> result.append('\u000C')
                'n' -> result.append('\n')
                'r' -> result.append('\r')
                't' -> result.append('\t')
                'u' -> result.append(readHex())
                else -> throw IllegalArgumentException("Invalid escape '\\$escape' at index ${position - 1}")
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun readHex(): Char {
        require(position + 4 <= text.length) { "Truncated \\u escape at index $position" }
        var value = 0
        repeat(4) {
            val digit = Character.digit(text[position++], 16)
            require(digit >= 0) { "Invalid hex digit at index ${position - 1}" }
            value = value * 16 + digit
        }
        return value.toChar()
    }

    /** A number as it is written, checked against the JSON grammar. */
    fun readNumber(): String {
        peek()
        val match = NUMBER.matchAt(text, position)
        requireNotNull(match) { "Expected a number at index $position" }
        position += match.value.length
        require(position >= text.length || !text[position].isLetterOrDigit() && text[position] != '.') {
            "Malformed number at index $position"
        }
        return match.value
    }

    private fun consumeLiteral(literal: String): Boolean {
        peek()
        if (!text.startsWith(literal, position)) return false
        val end = position + literal.length
        if (end < text.length && text[end].isLetterOrDigit()) return false
        position = end
        return true
    }

    fun readBoolean(): Boolean {
        if (consumeLiteral("true")) return true
        require(consumeLiteral("false")) { "Expected a boolean at index $position" }
        return false
    }

    /** Takes a `null` if one is next. */
    fun consumeNull(): Boolean = consumeLiteral("null")

    fun skipValue() {
        when (peek()) {
            '"' -> readString()
            '{' -> readObject { skipValue() }
            '[' -> readList { skipValue() }
            't', 'f' -> readBoolean()
            'n' -> require(consumeNull()) { "Unexpected value at index $position" }
            else -> readNumber()
        }
    }

    companion object {
        private const val MAXIMUM_DEPTH = 512
        private val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

        /** Appends [value] as a JSON string. */
        fun appendString(out: StringBuilder, value: String) {
            out.append('"')
            for (character in value) {
                when (character) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\b' -> out.append("\\b")
                    '\u000C' -> out.append("\\f")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> if (character.code < 0x20) {
                        out.append("\\u").append(character.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(character)
                    }
                }
            }
            out.append('"')
        }
    }
}
