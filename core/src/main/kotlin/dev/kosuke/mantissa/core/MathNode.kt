package dev.kosuke.mantissa.core

/**
 * Calculus operators placed in the editor, with slots ordered in cursor traversal order.
 */
enum class CalculusKind(val rawName: String) {
    Integral("integral"),
    Sum("sum"),
    Limit("limit"),
    Derivative("derivative");

    val initialSlots: List<List<MathNode>>
        get() = when (this) {
            Integral -> listOf(emptyList(), listOf(MathNode.Symbol("x")), emptyList(), emptyList())
            Sum -> listOf(emptyList(), listOf(MathNode.Symbol("k")), listOf(MathNode.Symbol("1")), listOf(MathNode.Symbol("∞")))
            Limit -> listOf(emptyList(), listOf(MathNode.Symbol("x")), emptyList())
            Derivative -> listOf(emptyList(), listOf(MathNode.Symbol("x")))
        }

    val slotCount: Int
        get() = when (this) {
            Integral -> 4
            Sum -> 4
            Limit -> 3
            Derivative -> 2
        }

    val functionName: String
        get() = when (this) {
            Integral -> "int"
            Sum -> "sum"
            Limit -> "lim"
            Derivative -> "diff"
        }

    companion object {
        fun fromRawName(name: String): CalculusKind? = entries.firstOrNull { it.rawName == name }
    }
}

/**
 * A node in a typeset or edited formula tree: either a single glyph symbol or a structure with slots.
 */
sealed class MathNode {
    data class Symbol(val text: String) : MathNode()
    data class Fraction(val numerator: List<MathNode>, val denominator: List<MathNode>) : MathNode()
    data class Radical(val index: List<MathNode>?, val radicand: List<MathNode>) : MathNode()
    data class Superscript(val content: List<MathNode>) : MathNode()
    data class Group(val content: List<MathNode>) : MathNode()
    data class Function(val name: String, val argument: List<MathNode>) : MathNode()
    data class Absolute(val content: List<MathNode>) : MathNode()
    data class Logarithm(val base: List<MathNode>, val argument: List<MathNode>) : MathNode()
    data class Calculus(val kind: CalculusKind, val slots: List<List<MathNode>>) : MathNode()
    data class Matrix(val rows: Int, val columns: Int, val cells: List<List<MathNode>>) : MathNode()

    val slotCount: Int
        get() = when (this) {
            is Symbol -> 0
            is Fraction -> 2
            is Radical -> if (index == null) 1 else 2
            is Superscript, is Group, is Function, is Absolute -> 1
            is Logarithm -> 2
            is Calculus -> kind.slotCount
            is Matrix -> cells.size
        }

    fun slot(index: Int): List<MathNode> {
        require(this !is Symbol) { "A symbol has no slots" }
        require(index in 0 until slotCount) { "Slot index $index out of bounds for slotCount $slotCount" }
        return when (this) {
            is Symbol -> throw IllegalArgumentException("A symbol has no slots")
            is Fraction -> if (index == 0) numerator else denominator
            is Radical -> if (this.index != null && index == 0) this.index else radicand
            is Superscript -> content
            is Group -> content
            is Absolute -> content
            is Function -> argument
            is Logarithm -> if (index == 0) base else argument
            is Calculus -> {
                require(index < slots.size) { "Calculus slot index $index out of bounds for ${slots.size} slots" }
                slots[index]
            }
            is Matrix -> cells[index]
        }
    }

    fun replacingSlot(index: Int, content: List<MathNode>): MathNode {
        require(this !is Symbol) { "A symbol has no slots" }
        require(index in 0 until slotCount) { "Slot index $index out of bounds for slotCount $slotCount" }
        val copy = content.toList()
        return when (this) {
            is Symbol -> throw IllegalArgumentException("A symbol has no slots")
            is Fraction -> if (index == 0) Fraction(copy, denominator) else Fraction(numerator, copy)
            is Radical -> {
                if (this.index != null && index == 0) {
                    Radical(copy, radicand)
                } else {
                    Radical(this.index, copy)
                }
            }
            is Superscript -> Superscript(copy)
            is Group -> Group(copy)
            is Absolute -> Absolute(copy)
            is Function -> Function(name, copy)
            is Logarithm -> if (index == 0) Logarithm(copy, argument) else Logarithm(base, copy)
            is Calculus -> {
                require(index < slots.size) { "Calculus slot index $index out of bounds for ${slots.size} slots" }
                val updated = slots.toMutableList()
                updated[index] = copy
                Calculus(kind, updated.toList())
            }
            is Matrix -> {
                val updated = cells.toMutableList()
                updated[index] = copy
                Matrix(rows, columns, updated.toList())
            }
        }
    }

    /**
     * True for a structure with nothing typed into it (an unfilled fraction, bare parentheses, …). A calculus operator is
     * empty when its expression is and the variable and the ends are still as it started them (or were cleared), so that
     * backspace removes it but never takes ends that have been filled in with it.
     */
    val isEmptyStructure: Boolean
        get() = when (this) {
            is Calculus -> slots[0].isEmpty() &&
                slots.zip(kind.initialSlots).all { (slot, initial) -> slot.isEmpty() || slot == initial }
            else -> slotCount > 0 && (0 until slotCount).all { slot(it).isEmpty() }
        }

    /**
     * Whether the slot [slot] ends at a closing parenthesis or bar, which the key `)` steps out of. The argument of a
     * logarithm does and its base does not; the expression of a derivative does and its variable does not.
     */
    fun isClosedByBracket(slot: Int): Boolean = when (this) {
        is Group, is Function, is Absolute -> true
        is Logarithm -> slot == 1
        is Calculus -> kind == CalculusKind.Derivative && slot == 0
        else -> false
    }

    /**
     * Where backspace goes from just after the structure: the slot that ends there on screen. For an operator of calculus that
     * is its expression, or, with the expression empty, the last of the ends that has been filled in.
     */
    val slotBeforeTheEnd: Int
        get() {
            if (this !is Calculus) return slotCount - 1
            if (slots[0].isNotEmpty()) return 0
            return slots.indices.lastOrNull { slots[it].isNotEmpty() && slots[it] != kind.initialSlots[it] } ?: 0
        }

    val isStructure: Boolean
        get() = slotCount > 0

    val symbolCharacter: Char?
        get() = if (this is Symbol) text.firstOrNull() else null

    companion object {
        private const val MAX_JSON_DEPTH = 512

        /** Serializes a node list to a deterministic JSON string for persistence. */
        fun encodeList(nodes: List<MathNode>): String {
            val sb = StringBuilder()
            appendNodeList(sb, nodes)
            return sb.toString()
        }

        /** Deserializes a node list previously produced by [encodeList]. */
        fun decodeList(json: String): List<MathNode> = JsonNodeDecoder(json).parseRootList()

        private fun appendNodeList(sb: StringBuilder, nodes: List<MathNode>) {
            sb.append('[')
            for ((i, node) in nodes.withIndex()) {
                if (i > 0) sb.append(',')
                appendNode(sb, node)
            }
            sb.append(']')
        }

        private fun appendNode(sb: StringBuilder, node: MathNode) {
            sb.append('{')
            when (node) {
                is Symbol -> {
                    appendKeyValueString(sb, "type", "symbol", first = true)
                    appendKeyValueString(sb, "text", node.text, first = false)
                }
                is Fraction -> {
                    appendKeyValueString(sb, "type", "fraction", first = true)
                    sb.append(",\"numerator\":")
                    appendNodeList(sb, node.numerator)
                    sb.append(",\"denominator\":")
                    appendNodeList(sb, node.denominator)
                }
                is Radical -> {
                    appendKeyValueString(sb, "type", "radical", first = true)
                    sb.append(",\"index\":")
                    if (node.index == null) {
                        sb.append("null")
                    } else {
                        appendNodeList(sb, node.index)
                    }
                    sb.append(",\"radicand\":")
                    appendNodeList(sb, node.radicand)
                }
                is Superscript -> {
                    appendKeyValueString(sb, "type", "superscript", first = true)
                    sb.append(",\"content\":")
                    appendNodeList(sb, node.content)
                }
                is Group -> {
                    appendKeyValueString(sb, "type", "group", first = true)
                    sb.append(",\"content\":")
                    appendNodeList(sb, node.content)
                }
                is Function -> {
                    appendKeyValueString(sb, "type", "function", first = true)
                    appendKeyValueString(sb, "name", node.name, first = false)
                    sb.append(",\"argument\":")
                    appendNodeList(sb, node.argument)
                }
                is Absolute -> {
                    appendKeyValueString(sb, "type", "absolute", first = true)
                    sb.append(",\"content\":")
                    appendNodeList(sb, node.content)
                }
                is Logarithm -> {
                    appendKeyValueString(sb, "type", "logarithm", first = true)
                    sb.append(",\"base\":")
                    appendNodeList(sb, node.base)
                    sb.append(",\"argument\":")
                    appendNodeList(sb, node.argument)
                }
                is Calculus -> {
                    appendKeyValueString(sb, "type", "calculus", first = true)
                    appendKeyValueString(sb, "kind", node.kind.rawName, first = false)
                    sb.append(",\"slots\":[")
                    for ((i, slot) in node.slots.withIndex()) {
                        if (i > 0) sb.append(',')
                        appendNodeList(sb, slot)
                    }
                    sb.append(']')
                }
                is Matrix -> {
                    appendKeyValueString(sb, "type", "matrix", first = true)
                    sb.append(",\"rows\":").append(node.rows)
                    sb.append(",\"columns\":").append(node.columns)
                    sb.append(",\"cells\":[")
                    for ((i, cell) in node.cells.withIndex()) {
                        if (i > 0) sb.append(',')
                        appendNodeList(sb, cell)
                    }
                    sb.append(']')
                }
            }
            sb.append('}')
        }

        private fun appendKeyValueString(sb: StringBuilder, key: String, value: String, first: Boolean) {
            if (!first) sb.append(',')
            appendJsonString(sb, key)
            sb.append(':')
            appendJsonString(sb, value)
        }

        private fun appendJsonString(sb: StringBuilder, text: String) {
            sb.append('"')
            for (ch in text) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> {
                        val code = ch.code
                        if (code < 0x20) {
                            sb.append("\\u00")
                            sb.append(HEX_DIGITS[(code ushr 4) and 0xF])
                            sb.append(HEX_DIGITS[code and 0xF])
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
            sb.append('"')
        }

        private const val HEX_DIGITS = "0123456789abcdef"

        private class JsonNodeDecoder(private val input: String) {
            private var pos = 0

            fun parseRootList(): List<MathNode> {
                skipWhitespace()
                val nodes = parseNodeList(0)
                skipWhitespace()
                if (pos != input.length) {
                    throw IllegalArgumentException("Unexpected trailing JSON content at index $pos")
                }
                return nodes
            }

            private fun skipWhitespace() {
                while (pos < input.length) {
                    val ch = input[pos]
                    if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                        pos++
                    } else {
                        break
                    }
                }
            }

            private fun expectChar(expected: Char) {
                skipWhitespace()
                if (pos >= input.length || input[pos] != expected) {
                    throw IllegalArgumentException("Expected '$expected' at index $pos")
                }
                pos++
            }

            private fun peekChar(): Char {
                skipWhitespace()
                if (pos >= input.length) {
                    throw IllegalArgumentException("Unexpected end of JSON input at index $pos")
                }
                return input[pos]
            }

            private fun parseNodeList(depth: Int): List<MathNode> {
                if (depth > MAX_JSON_DEPTH) {
                    throw IllegalArgumentException("JSON nesting depth exceeds $MAX_JSON_DEPTH")
                }
                expectChar('[')
                skipWhitespace()
                if (pos < input.length && input[pos] == ']') {
                    pos++
                    return emptyList()
                }
                val result = ArrayList<MathNode>()
                while (true) {
                    result.add(parseNode(depth + 1))
                    val next = peekChar()
                    if (next == ',') {
                        pos++
                    } else if (next == ']') {
                        pos++
                        return result
                    } else {
                        throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                    }
                }
            }

            private fun parseNodeListList(depth: Int): List<List<MathNode>> {
                if (depth > MAX_JSON_DEPTH) {
                    throw IllegalArgumentException("JSON nesting depth exceeds $MAX_JSON_DEPTH")
                }
                expectChar('[')
                skipWhitespace()
                if (pos < input.length && input[pos] == ']') {
                    pos++
                    return emptyList()
                }
                val result = ArrayList<List<MathNode>>()
                while (true) {
                    result.add(parseNodeList(depth + 1))
                    val next = peekChar()
                    if (next == ',') {
                        pos++
                    } else if (next == ']') {
                        pos++
                        return result
                    } else {
                        throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                    }
                }
            }

            private fun parseNode(depth: Int): MathNode {
                if (depth > MAX_JSON_DEPTH) {
                    throw IllegalArgumentException("JSON nesting depth exceeds $MAX_JSON_DEPTH")
                }
                expectChar('{')
                skipWhitespace()
                if (pos < input.length && input[pos] == '}') {
                    throw IllegalArgumentException("Empty MathNode JSON object at index $pos")
                }
                val fields = LinkedHashMap<String, Any?>()
                while (true) {
                    val key = parseString()
                    if (fields.containsKey(key)) {
                        throw IllegalArgumentException("Duplicate JSON key '$key' at index $pos")
                    }
                    expectChar(':')
                    val value = parseFieldValue(key, depth)
                    fields[key] = value
                    val next = peekChar()
                    if (next == ',') {
                        pos++
                    } else if (next == '}') {
                        pos++
                        break
                    } else {
                        throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                    }
                }
                return buildNode(fields)
            }

            private fun parseFieldValue(key: String, depth: Int): Any? {
                skipWhitespace()
                if (pos >= input.length) {
                    throw IllegalArgumentException("Unexpected end of JSON while reading '$key'")
                }
                return when (key) {
                    "type", "text", "name", "kind" -> parseString()
                    "numerator", "denominator", "content", "argument", "base", "radicand" -> parseNodeList(depth + 1)
                    "index" -> {
                        if (input.startsWith("null", pos)) {
                            pos += 4
                            null
                        } else {
                            parseNodeList(depth + 1)
                        }
                    }
                    "slots", "cells" -> parseNodeListList(depth + 1)
                    "rows", "columns" -> parseInt()
                    else -> throw IllegalArgumentException("Unknown MathNode field '$key'")
                }
            }

            @Suppress("UNCHECKED_CAST")
            private fun buildNode(fields: Map<String, Any?>): MathNode {
                val type = fields["type"] as? String
                    ?: throw IllegalArgumentException("Missing 'type' field in MathNode JSON")
                return when (type) {
                    "symbol" -> {
                        requireKeys(fields, "type", "text")
                        Symbol(fields["text"] as String)
                    }
                    "fraction" -> {
                        requireKeys(fields, "type", "numerator", "denominator")
                        Fraction(
                            numerator = fields["numerator"] as List<MathNode>,
                            denominator = fields["denominator"] as List<MathNode>,
                        )
                    }
                    "radical" -> {
                        requireKeys(fields, "type", "index", "radicand")
                        Radical(
                            index = fields["index"] as List<MathNode>?,
                            radicand = fields["radicand"] as List<MathNode>,
                        )
                    }
                    "superscript" -> {
                        requireKeys(fields, "type", "content")
                        Superscript(fields["content"] as List<MathNode>)
                    }
                    "group" -> {
                        requireKeys(fields, "type", "content")
                        Group(fields["content"] as List<MathNode>)
                    }
                    "function" -> {
                        requireKeys(fields, "type", "name", "argument")
                        Function(
                            name = fields["name"] as String,
                            argument = fields["argument"] as List<MathNode>,
                        )
                    }
                    "absolute" -> {
                        requireKeys(fields, "type", "content")
                        Absolute(fields["content"] as List<MathNode>)
                    }
                    "logarithm" -> {
                        requireKeys(fields, "type", "base", "argument")
                        Logarithm(
                            base = fields["base"] as List<MathNode>,
                            argument = fields["argument"] as List<MathNode>,
                        )
                    }
                    "calculus" -> {
                        requireKeys(fields, "type", "kind", "slots")
                        val kindName = fields["kind"] as String
                        val kind = CalculusKind.fromRawName(kindName)
                            ?: throw IllegalArgumentException("Unknown CalculusKind '$kindName'")
                        val slots = fields["slots"] as List<List<MathNode>>
                        if (slots.size != kind.slotCount) {
                            throw IllegalArgumentException(
                                "Calculus '$kindName' expected ${kind.slotCount} slots, got ${slots.size}",
                            )
                        }
                        Calculus(kind, slots)
                    }
                    "matrix" -> {
                        requireKeys(fields, "type", "rows", "columns", "cells")
                        val rows = fields["rows"] as Int
                        val columns = fields["columns"] as Int
                        val cells = fields["cells"] as List<List<MathNode>>
                        if (rows <= 0 || columns <= 0 || rows.toLong() * columns.toLong() != cells.size.toLong()) {
                            throw IllegalArgumentException(
                                "Invalid matrix dimensions ${rows}x$columns for ${cells.size} cells",
                            )
                        }
                        Matrix(rows, columns, cells)
                    }
                    else -> throw IllegalArgumentException("Unknown MathNode type '$type'")
                }
            }

            private fun requireKeys(fields: Map<String, Any?>, vararg expected: String) {
                if (fields.size != expected.size || !expected.all { fields.containsKey(it) }) {
                    throw IllegalArgumentException("Invalid fields for MathNode '${fields["type"]}': ${fields.keys}")
                }
            }

            private fun parseString(): String {
                expectChar('"')
                val sb = StringBuilder()
                while (pos < input.length) {
                    val ch = input[pos++]
                    when (ch) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            if (pos >= input.length) {
                                throw IllegalArgumentException("Unterminated escape sequence at index $pos")
                            }
                            when (val esc = input[pos++]) {
                                '"' -> sb.append('"')
                                '\\' -> sb.append('\\')
                                '/' -> sb.append('/')
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> sb.append(parseHex4())
                                else -> throw IllegalArgumentException("Invalid JSON escape '\\$esc' at index ${pos - 1}")
                            }
                        }
                        else -> {
                            if (ch.code < 0x20) {
                                throw IllegalArgumentException("Unescaped control character in JSON string at index ${pos - 1}")
                            }
                            sb.append(ch)
                        }
                    }
                }
                throw IllegalArgumentException("Unterminated JSON string")
            }

            private fun parseHex4(): Char {
                if (pos + 4 > input.length) {
                    throw IllegalArgumentException("Truncated \\u escape at index $pos")
                }
                var value = 0
                repeat(4) {
                    val ch = input[pos++]
                    val digit = when (ch) {
                        in '0'..'9' -> ch - '0'
                        in 'a'..'f' -> ch - 'a' + 10
                        in 'A'..'F' -> ch - 'A' + 10
                        else -> throw IllegalArgumentException("Invalid hex digit '$ch' in \\u escape")
                    }
                    value = (value shl 4) or digit
                }
                return value.toChar()
            }

            private fun parseInt(): Int {
                skipWhitespace()
                if (pos >= input.length) {
                    throw IllegalArgumentException("Expected integer at index $pos")
                }
                val start = pos
                if (input[pos] == '-') {
                    pos++
                }
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid JSON integer at index $start")
                }
                if (input[pos] == '0') {
                    pos++
                    if (pos < input.length && input[pos] in '0'..'9') {
                        throw IllegalArgumentException("Leading zero in JSON integer at index $start")
                    }
                } else {
                    while (pos < input.length && input[pos] in '0'..'9') {
                        pos++
                    }
                }
                if (pos < input.length && (input[pos] == '.' || input[pos] == 'e' || input[pos] == 'E')) {
                    throw IllegalArgumentException("Non-integer JSON number at index $start")
                }
                return input.substring(start, pos).toIntOrNull()
                    ?: throw IllegalArgumentException("JSON integer out of Int range at index $start")
            }
        }
    }
}
