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

    /**
     * The nodes are written as the iOS app writes them (the form Swift gives an enum with associated values:
     * `{"symbol":{"_0":"1"}}`, `{"fraction":{"numerator":[…],"denominator":[…]}}`), so that a history moves between the two.
     * The form that earlier versions of this app wrote (`{"type":"symbol","text":"1"}`) is still read.
     */
    companion object {
        /** Serializes a node list to a deterministic JSON string. */
        fun encodeList(nodes: List<MathNode>): String = StringBuilder().also { appendNodes(it, nodes) }.toString()

        /** Deserializes a node list, in either form. */
        fun decodeList(json: String): List<MathNode> {
            val reader = JsonReader(json)
            val nodes = readList(reader)
            reader.expectEnd()
            return nodes
        }

        /** Reads a node list that is the next value of [reader]. */
        fun readList(reader: JsonReader): List<MathNode> = reader.readList { readNode(reader) }

        private fun appendNodes(out: StringBuilder, nodes: List<MathNode>) {
            out.append('[')
            for ((index, node) in nodes.withIndex()) {
                if (index > 0) out.append(',')
                appendNode(out, node)
            }
            out.append(']')
        }

        private fun appendNodeLists(out: StringBuilder, lists: List<List<MathNode>>) {
            out.append('[')
            for ((index, list) in lists.withIndex()) {
                if (index > 0) out.append(',')
                appendNodes(out, list)
            }
            out.append(']')
        }

        private fun appendNode(out: StringBuilder, node: MathNode) {
            fun open(name: String, key: String) {
                out.append("{\"").append(name).append("\":{\"").append(key).append("\":")
            }
            fun next(key: String) {
                out.append(",\"").append(key).append("\":")
            }
            when (node) {
                is Symbol -> {
                    open("symbol", "_0")
                    JsonReader.appendString(out, node.text)
                }
                is Fraction -> {
                    open("fraction", "numerator")
                    appendNodes(out, node.numerator)
                    next("denominator")
                    appendNodes(out, node.denominator)
                }
                is Radical -> {
                    // A square root has no index at all, as Swift leaves out an empty optional.
                    if (node.index == null) {
                        open("radical", "radicand")
                    } else {
                        open("radical", "index")
                        appendNodes(out, node.index)
                        next("radicand")
                    }
                    appendNodes(out, node.radicand)
                }
                is Superscript -> {
                    open("superscript", "_0")
                    appendNodes(out, node.content)
                }
                is Group -> {
                    open("group", "_0")
                    appendNodes(out, node.content)
                }
                is Function -> {
                    open("function", "name")
                    JsonReader.appendString(out, node.name)
                    next("argument")
                    appendNodes(out, node.argument)
                }
                is Absolute -> {
                    open("absolute", "_0")
                    appendNodes(out, node.content)
                }
                is Logarithm -> {
                    open("logarithm", "base")
                    appendNodes(out, node.base)
                    next("argument")
                    appendNodes(out, node.argument)
                }
                is Calculus -> {
                    open("calculus", "_0")
                    JsonReader.appendString(out, node.kind.rawName)
                    next("_1")
                    appendNodeLists(out, node.slots)
                }
                is Matrix -> {
                    open("matrix", "rows")
                    out.append(node.rows)
                    next("columns")
                    out.append(node.columns)
                    next("cells")
                    appendNodeLists(out, node.cells)
                }
            }
            out.append("}}")
        }

        private val CASES = setOf(
            "symbol", "fraction", "radical", "superscript", "group", "function", "absolute", "logarithm", "calculus", "matrix",
        )

        private fun readNode(reader: JsonReader): MathNode {
            val fields = HashMap<String, Any?>()
            var case: String? = null
            reader.readObject { key ->
                if (key in CASES) {
                    require(case == null && fields.isEmpty()) { "A node has one case" }
                    case = key
                    reader.readObject { inner -> fields[inner] = readField(reader, inner) }
                } else {
                    require(case == null) { "A node has one case" }
                    fields[key] = readField(reader, key)
                }
            }
            val swift = case
            return if (swift != null) {
                build(swift, fields, content = "_0", kind = "_0", slots = "_1", text = "_0")
            } else {
                val type = requireNotNull(fields.remove("type") as? String) { "Missing 'type' in a node" }
                // The earlier form always wrote the index of a root, as null for a square root.
                build(type, fields, content = "content", kind = "kind", slots = "slots", text = "text")
            }
        }

        private fun readField(reader: JsonReader, key: String): Any? = when (key) {
            "type", "text", "name", "kind" -> reader.readString()
            "rows", "columns" -> requireNotNull(reader.readNumber().toIntOrNull()) { "Not a whole number: $key" }
            "slots", "cells", "_1" -> reader.readList { readList(reader) }
            "numerator", "denominator", "content", "argument", "base", "radicand" -> readList(reader)
            "index" -> if (reader.consumeNull()) null else readList(reader)
            "_0" -> if (reader.peek() == '"') reader.readString() else readList(reader)
            else -> throw IllegalArgumentException("Unknown field '$key' in a node")
        }

        @Suppress("UNCHECKED_CAST")
        private fun build(
            type: String,
            fields: Map<String, Any?>,
            content: String,
            kind: String,
            slots: String,
            text: String,
        ): MathNode {
            fun expect(vararg keys: String) {
                require(fields.size == keys.size && keys.all(fields::containsKey)) {
                    "Wrong fields for a $type node: ${fields.keys}"
                }
            }
            fun nodes(key: String) = requireNotNull(fields[key] as? List<MathNode>) { "Missing $key" }
            fun lists(key: String) = requireNotNull(fields[key] as? List<List<MathNode>>) { "Missing $key" }
            fun string(key: String) = requireNotNull(fields[key] as? String) { "Missing $key" }
            return when (type) {
                "symbol" -> {
                    expect(text)
                    Symbol(string(text))
                }
                "fraction" -> {
                    expect("numerator", "denominator")
                    Fraction(nodes("numerator"), nodes("denominator"))
                }
                "radical" -> {
                    if ("index" in fields) expect("index", "radicand") else expect("radicand")
                    Radical(fields["index"] as List<MathNode>?, nodes("radicand"))
                }
                "superscript" -> {
                    expect(content)
                    Superscript(nodes(content))
                }
                "group" -> {
                    expect(content)
                    Group(nodes(content))
                }
                "function" -> {
                    expect("name", "argument")
                    Function(string("name"), nodes("argument"))
                }
                "absolute" -> {
                    expect(content)
                    Absolute(nodes(content))
                }
                "logarithm" -> {
                    expect("base", "argument")
                    Logarithm(nodes("base"), nodes("argument"))
                }
                "calculus" -> {
                    expect(kind, slots)
                    val name = string(kind)
                    val calculus = requireNotNull(CalculusKind.fromRawName(name)) { "Unknown operator '$name'" }
                    val values = lists(slots)
                    require(values.size == calculus.slotCount) { "$name has ${calculus.slotCount} slots, not ${values.size}" }
                    Calculus(calculus, values)
                }
                "matrix" -> {
                    expect("rows", "columns", "cells")
                    val rows = fields["rows"] as Int
                    val columns = fields["columns"] as Int
                    val cells = lists("cells")
                    require(rows > 0 && columns > 0 && rows.toLong() * columns == cells.size.toLong()) {
                        "A ${rows}x$columns matrix cannot have ${cells.size} cells"
                    }
                    Matrix(rows, columns, cells)
                }
                else -> throw IllegalArgumentException("Unknown node type '$type'")
            }
        }
    }
}
