package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.fail
import java.nio.charset.StandardCharsets

/**
 * Minimal zero-dependency JSON AST and parser for deterministic oracle test vectors.
 */
sealed class JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue() {
        fun requireObj(key: String): Obj =
            (fields[key] as? Obj) ?: error("Missing object field '$key'")

        fun requireString(key: String): String =
            (fields[key] as? Str)?.value ?: error("Missing string field '$key'")

        fun optionalString(key: String): String? =
            when (val v = fields[key]) {
                null, Null -> null
                is Str -> v.value
                else -> error("Field '$key' is not a string: $v")
            }

        fun requireInt(key: String): Int =
            (fields[key] as? Num)?.raw?.toInt() ?: error("Missing int field '$key'")

        fun requireArray(key: String): List<JsonValue> =
            (fields[key] as? Arr)?.items ?: error("Missing array field '$key'")
    }

    data class Arr(val items: List<JsonValue>) : JsonValue()
    data class Str(val value: String) : JsonValue()
    data class Num(val raw: String) : JsonValue()
    data class Bool(val value: Boolean) : JsonValue()
    data object Null : JsonValue()
}

object MiniJson {
    fun parse(text: String): JsonValue {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        require(parser.isAtEnd()) { "Trailing characters at position ${parser.pos}" }
        return value
    }

    private class Parser(private val src: String) {
        var pos: Int = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            require(pos < src.length) { "Unexpected end of JSON input" }
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonValue.Str(parseString())
                't' -> {
                    expect("true")
                    JsonValue.Bool(true)
                }
                'f' -> {
                    expect("false")
                    JsonValue.Bool(false)
                }
                'n' -> {
                    expect("null")
                    JsonValue.Null
                }
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected character '$ch' at position $pos")
            }
        }

        private fun expect(literal: String) {
            require(src.startsWith(literal, pos)) { "Expected '$literal' at position $pos" }
            pos += literal.length
        }

        private fun parseObject(): JsonValue.Obj {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, JsonValue>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return JsonValue.Obj(map)
            }
            while (true) {
                skipWhitespace()
                require(pos < src.length && src[pos] == '"') { "Expected string key at position $pos" }
                val key = parseString()
                skipWhitespace()
                require(pos < src.length && src[pos] == ':') { "Expected ':' at position $pos" }
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                require(pos < src.length) { "Unterminated JSON object" }
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonValue.Obj(map)
                    }
                    else -> error("Expected ',' or '}' at position $pos")
                }
            }
        }

        private fun parseArray(): JsonValue.Arr {
            pos++ // '['
            skipWhitespace()
            val items = ArrayList<JsonValue>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return JsonValue.Arr(items)
            }
            while (true) {
                items.add(parseValue())
                skipWhitespace()
                require(pos < src.length) { "Unterminated JSON array" }
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonValue.Arr(items)
                    }
                    else -> error("Expected ',' or ']' at position $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(pos < src.length) { "Unterminated escape sequence" }
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(pos + 4 <= src.length) { "Invalid unicode escape at $pos" }
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> error("Unknown escape '\\$esc' at position $pos")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated JSON string")
        }

        private fun parseNumber(): JsonValue.Num {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos < src.length && src[pos] == '.') {
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            return JsonValue.Num(src.substring(start, pos))
        }
    }
}

object TestResources {
    fun loadJsonObject(fileName: String): JsonValue.Obj {
        val stream = TestResources::class.java.classLoader.getResourceAsStream(fileName)
            ?: error("Reference vector resource '$fileName' not found on test classpath")
        val text = stream.use { it.readBytes().toString(StandardCharsets.UTF_8) }
        return MiniJson.parse(text) as JsonValue.Obj
    }
}

/** Deterministic SplitMix64 generator matching iOS Mantissa's TestSupport.swift. */
class SplitMix64(var state: ULong) {
    fun next(): ULong {
        state += 0x9E37_79B9_7F4A_7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
        z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
        return z xor (z shr 31)
    }
}

fun randomBigInt(limbCount: Int, generator: SplitMix64): BigInt {
    var value = BigInt(0)
    val base = BigInt(4_294_967_296L)
    repeat(limbCount) {
        val limb: Long = when (generator.next() % 5uL) {
            0uL -> 0L
            1uL -> 0xFFFF_FFFFL
            2uL -> 0x8000_0000L
            else -> (generator.next() and 0xFFFF_FFFFuL).toLong()
        }
        value = value * base + BigInt(limb)
    }
    return value
}

fun assertMathError(expected: MathError, block: () -> Unit) {
    try {
        block()
        fail<Unit>("Expected MathException($expected) but no exception was thrown")
    } catch (e: MathException) {
        assertEquals(expected, e.error, "Expected MathError.$expected but got MathError.${e.error}")
    }
}

fun requireDecimal(text: String): BigDecimal =
    BigDecimal.parse(text) ?: error("Cannot parse BigDecimal: '$text'")

fun parseDecimalOrFraction(text: String, precision: Int = 80): BigDecimal {
    val slash = text.indexOf('/')
    if (slash >= 0) {
        val num = BigInt.parse(text.substring(0, slash)) ?: error("Invalid numerator in '$text'")
        val den = BigInt.parse(text.substring(slash + 1)) ?: error("Invalid denominator in '$text'")
        return BigDecimal.fromRational(Rational(num, den), precision)
    }
    return requireDecimal(text)
}

/** Returns true if [actual] and [expected] agree to [digits] significant digits (relative error <= 10^-(digits)). */
fun decimalsAgree(actual: BigDecimal, expected: BigDecimal, digits: Int = 45): Boolean {
    if (actual == expected) return true
    val diff = (actual - expected).magnitude
    val scale = expected.magnitude
    if (scale.isZero) return diff <= BigDecimal(BigInt.ONE, -digits)
    return diff <= scale * BigDecimal(BigInt.ONE, -digits)
}
