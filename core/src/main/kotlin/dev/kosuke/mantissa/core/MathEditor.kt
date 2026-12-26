package dev.kosuke.mantissa.core

/**
 * A position in a [MathEditor]: line index, path of structure steps, and offset within the reached sequence.
 */
data class MathCursor(
    val line: Int = 0,
    val path: List<Step> = emptyList(),
    val offset: Int = 0,
) {
    data class Step(val index: Int, val slot: Int)
}

/**
 * Stateful structured formula editor model behind the math keyboard.
 */
class MathEditor(
    initialLines: List<List<MathNode>> = listOf(emptyList()),
    initialCursor: MathCursor? = null,
) {
    var lines: List<List<MathNode>> = if (initialLines.isEmpty()) listOf(emptyList()) else initialLines.map { it.toList() }
        internal set

    var cursor: MathCursor = initialCursor?.copy(path = initialCursor.path.toList()) ?: MathCursor(
        line = lines.lastIndex,
        path = emptyList(),
        offset = lines.last().size,
    )
        internal set

    val isEmpty: Boolean
        get() = lines.all { it.isEmpty() }

    val isValid: Boolean
        get() {
            if (cursor.line !in lines.indices) return false
            var sequence = lines[cursor.line]
            for (step in cursor.path) {
                if (step.index !in sequence.indices) return false
                val node = sequence[step.index]
                if (step.slot !in 0 until node.slotCount) return false
                if (node is MathNode.Calculus && step.slot >= node.slots.size) return false
                if (node is MathNode.Matrix && step.slot >= node.cells.size) return false
                sequence = node.slot(step.slot)
            }
            return cursor.offset in 0..sequence.size
        }

    internal val currentSequence: List<MathNode>
        get() = sequence(lines[cursor.line], cursor.path)

    internal val container: MathNode?
        get() {
            val step = cursor.path.lastOrNull() ?: return null
            var seq = lines[cursor.line]
            for (i in 0 until cursor.path.size - 1) {
                val s = cursor.path[i]
                seq = seq[s.index].slot(s.slot)
            }
            return seq[step.index]
        }

    fun copy(): MathEditor = MathEditor(lines.map { it.toList() }, cursor.copy(path = cursor.path.toList()))

    internal fun <T> edit(body: (MutableList<MathNode>, Int) -> Pair<Int, T>): T {
        val (updatedLine, pair) = update(lines[cursor.line], cursor.path) { seq ->
            body(seq, cursor.offset)
        }
        val (newOffset, result) = pair
        val updatedLines = lines.toMutableList()
        updatedLines[cursor.line] = updatedLine
        lines = updatedLines.toList()
        cursor = cursor.copy(offset = newOffset)
        return result
    }

    private fun enter(index: Int, slot: Int, atEnd: Boolean = false) {
        val newPath = cursor.path + MathCursor.Step(index = index, slot = slot)
        val seq = sequence(lines[cursor.line], newPath)
        cursor = cursor.copy(path = newPath, offset = if (atEnd) seq.size else 0)
    }

    /** Runs an edit that can put a structure inside others, and takes it back when that would nest them too deeply. */
    internal fun keepingDepth(body: () -> Unit): Boolean {
        val linesBefore = lines
        val cursorBefore = cursor
        body()
        if (lines.none { it.nestsDeeperThan(MAX_EDITOR_NESTING) }) return true
        lines = linesBefore
        cursor = cursorBefore
        return false
    }

    /**
     * Inserts a structure at the cursor and moves into slot [enteringSlot] of it. Returns false, and changes nothing, when it
     * would nest too deeply there.
     */
    internal fun insertStructure(node: MathNode, enteringSlot: Int = 0): Boolean = keepingDepth {
        val index = edit { seq, offset ->
            seq.add(offset, node)
            offset to offset
        }
        enter(index = index, slot = enteringSlot)
    }

    fun insert(text: String) {
        when (text) {
            "(" -> openBracket()
            ")" -> closeEnclosing()
            "," -> if (!goToNextCell()) insertNode(MathNode.Symbol(text))
            else -> insertNode(MathNode.Symbol(text))
        }
    }

    private fun openBracket() {
        val prefix = StringBuilder()
        val seq = currentSequence
        for (i in cursor.offset - 1 downTo 0) {
            val node = seq[i] as? MathNode.Symbol ?: break
            if (node.text.length != 1) break
            val ch = node.text[0]
            if (ch !in 'a'..'z' && ch !in 'A'..'Z') break
            prefix.append(ch)
        }
        val letters = prefix.reverse().toString()
        val match = FunctionName.spellings.firstOrNull { (spelling, function) ->
            !function.isCalculus && letters.endsWith(spelling)
        }
        if (match == null) {
            insertGroup()
            return
        }
        val length = match.first.length
        val linesBefore = lines
        val cursorBefore = cursor
        edit { sequence, offset ->
            sequence.subList(offset - length, offset).clear()
            (offset - length) to Unit
        }
        // Where the function cannot go, its letters stay.
        if (!insertStructure(MathNode.Function(name = match.first, argument = emptyList()))) {
            lines = linesBefore
            cursor = cursorBefore
        }
    }

    fun insertLiteral(text: String) {
        insertNode(MathNode.Symbol(text))
    }

    private fun insertNode(node: MathNode) {
        edit { sequence, offset ->
            sequence.add(offset, node)
            (offset + 1) to Unit
        }
    }

    fun insertGroup() {
        insertStructure(MathNode.Group(emptyList()))
    }

    fun insertAbsolute() {
        insertStructure(MathNode.Absolute(emptyList()))
    }

    fun insertFunction(name: String) {
        insertStructure(MathNode.Function(name = name, argument = emptyList()))
    }

    fun insertLogarithm() {
        insertStructure(MathNode.Logarithm(base = emptyList(), argument = emptyList()))
    }

    fun insertCalculus(kind: CalculusKind) {
        insertStructure(MathNode.Calculus(kind = kind, slots = kind.initialSlots))
    }

    fun insertRadical(withIndex: Boolean = false) {
        insertStructure(MathNode.Radical(index = if (withIndex) emptyList() else null, radicand = emptyList()))
    }

    fun insertPower() {
        insertStructure(MathNode.Superscript(emptyList()))
    }

    fun insertFraction() {
        keepingDepth {
            val (index, hasNumerator) = edit { sequence, offset ->
                val start = operandStart(sequence, offset)
                val numerator = sequence.subList(start, offset).toList()
                sequence.subList(start, offset).clear()
                sequence.add(start, MathNode.Fraction(numerator = numerator, denominator = emptyList()))
                start to (start to numerator.isNotEmpty())
            }
            enter(index = index, slot = if (hasNumerator) 1 else 0)
        }
    }

    /**
     * `)` closes the innermost thing that is open around the cursor, wherever inside it the cursor is: in `(x²)` the key
     * closes the parentheses from inside the exponent, and likewise from a denominator or a root. A single `(` typed as it is
     * (held on the parentheses key) is closed by a single `)`. With nothing open the key does nothing.
     */
    private fun closeEnclosing() {
        var depth = cursor.path.size
        var end = cursor.offset
        while (true) {
            val path = cursor.path.take(depth)
            if (hasOpenBracket(sequence(lines[cursor.line], path), end)) {
                cursor = cursor.copy(path = path, offset = end)
                insertNode(MathNode.Symbol(")"))
                return
            }
            if (depth == 0) return
            val step = cursor.path[depth - 1]
            val node = sequence(lines[cursor.line], cursor.path.take(depth - 1))[step.index]
            if (node.isClosedByBracket(step.slot)) {
                cursor = cursor.copy(path = cursor.path.take(depth - 1), offset = step.index + 1)
                return
            }
            // The base of a logarithm is not ended by `)`, and neither is what the logarithm is in.
            if (node is MathNode.Logarithm) return
            depth -= 1
            end = step.index + 1
        }
    }

    private fun hasOpenBracket(nodes: List<MathNode>, end: Int): Boolean {
        var open = 0
        for (node in nodes.subList(0, end)) {
            val text = (node as? MathNode.Symbol)?.text
            if (text == "(") open += 1
            if (text == ")" && open > 0) open -= 1
        }
        return open > 0
    }

    fun moveCursor(target: MathCursor): Boolean {
        val before = cursor
        cursor = target.copy(path = target.path.toList())
        if (isValid) return true
        cursor = before
        return false
    }

    fun moveRight() {
        val sequence = currentSequence
        if (cursor.offset < sequence.size) {
            if (sequence[cursor.offset].isStructure) {
                enter(index = cursor.offset, slot = 0)
            } else {
                cursor = cursor.copy(offset = cursor.offset + 1)
            }
            return
        }
        val step = cursor.path.lastOrNull()
        val node = container
        if (step != null && node != null) {
            if (step.slot + 1 < node.slotCount) {
                val newPath = cursor.path.toMutableList()
                newPath[newPath.lastIndex] = step.copy(slot = step.slot + 1)
                cursor = cursor.copy(path = newPath.toList(), offset = 0)
            } else {
                cursor = cursor.copy(path = cursor.path.dropLast(1), offset = step.index + 1)
            }
            return
        }
        if (cursor.line + 1 < lines.size) {
            cursor = MathCursor(line = cursor.line + 1, path = emptyList(), offset = 0)
        }
    }

    fun moveLeft() {
        val sequence = currentSequence
        if (cursor.offset > 0) {
            val node = sequence[cursor.offset - 1]
            if (node.isStructure) {
                enter(index = cursor.offset - 1, slot = node.slotCount - 1, atEnd = true)
            } else {
                cursor = cursor.copy(offset = cursor.offset - 1)
            }
            return
        }
        val step = cursor.path.lastOrNull()
        val node = container
        if (step != null && node != null) {
            if (step.slot > 0) {
                val newPath = cursor.path.toMutableList()
                newPath[newPath.lastIndex] = step.copy(slot = step.slot - 1)
                cursor = cursor.copy(path = newPath.toList(), offset = node.slot(step.slot - 1).size)
            } else {
                cursor = cursor.copy(path = cursor.path.dropLast(1), offset = step.index)
            }
            return
        }
        if (cursor.line > 0) {
            val previousLine = cursor.line - 1
            cursor = MathCursor(line = previousLine, path = emptyList(), offset = lines[previousLine].size)
        }
    }

    /**
     * Deletes backwards. A symbol goes; a structure with something in it is entered from its end, so that its contents are
     * deleted first; an empty structure goes whole. From just after a closing parenthesis or bar the cursor goes inside even
     * when there is nothing there, so that deleting a `)` never takes the function away with it; the next backspace does.
     */
    fun backspace() {
        if (cursor.offset > 0) {
            val node = currentSequence[cursor.offset - 1]
            val slot = node.slotBeforeTheEnd
            if (node.isStructure && (!node.isEmptyStructure || node.isClosedByBracket(slot))) {
                enter(index = cursor.offset - 1, slot = slot, atEnd = true)
            } else {
                edit { sequence, offset ->
                    sequence.removeAt(offset - 1)
                    (offset - 1) to Unit
                }
            }
            return
        }
        val step = cursor.path.lastOrNull()
        val node = container
        if (step != null && node != null) {
            if (node.isEmptyStructure) {
                cursor = cursor.copy(path = cursor.path.dropLast(1), offset = step.index)
                edit { sequence, offset ->
                    sequence.removeAt(step.index)
                    offset to Unit
                }
            } else {
                moveLeft()
            }
            return
        }
        if (cursor.line > 0 && lines[cursor.line].isEmpty()) {
            val updatedLines = lines.toMutableList()
            updatedLines.removeAt(cursor.line)
            val previousLine = cursor.line - 1
            lines = updatedLines.toList()
            cursor = MathCursor(line = previousLine, path = emptyList(), offset = lines[previousLine].size)
        }
    }

    fun newLine() {
        if (goToNextRow()) return
        val updatedLines = lines.toMutableList()
        updatedLines.add(cursor.line + 1, emptyList())
        lines = updatedLines.toList()
        cursor = MathCursor(line = cursor.line + 1, path = emptyList(), offset = 0)
    }

    fun clear() {
        lines = listOf(emptyList())
        cursor = MathCursor()
    }

    override fun equals(other: Any?): Boolean =
        other is MathEditor && lines == other.lines && cursor == other.cursor

    override fun hashCode(): Int = 31 * lines.hashCode() + cursor.hashCode()

    companion object {
        internal fun sequence(root: List<MathNode>, path: List<MathCursor.Step>, from: Int = 0): List<MathNode> {
            var current = root
            for (i in from until path.size) {
                val step = path[i]
                current = current[step.index].slot(step.slot)
            }
            return current
        }

        internal fun <T> update(
            root: List<MathNode>,
            path: List<MathCursor.Step>,
            from: Int = 0,
            body: (MutableList<MathNode>) -> T,
        ): Pair<List<MathNode>, T> {
            if (from >= path.size) {
                val mutable = root.toMutableList()
                val result = body(mutable)
                return mutable.toList() to result
            }
            val step = path[from]
            val node = root[step.index]
            val (updatedInner, result) = update(node.slot(step.slot), path, from + 1, body)
            val mutable = root.toMutableList()
            mutable[step.index] = node.replacingSlot(step.slot, updatedInner)
            return mutable.toList() to result
        }

        internal fun operandStart(sequence: List<MathNode>, before: Int): Int {
            require(before in 0..sequence.size) { "Offset $before out of bounds for sequence of size ${sequence.size}" }
            fun isPostfix(node: MathNode): Boolean {
                if (node is MathNode.Superscript) return true
                val ch = node.symbolCharacter ?: return false
                return ch == '!' || ch == '%' || ch == '°'
            }

            var start = before
            while (start > 0 && isPostfix(sequence[start - 1])) {
                start -= 1
            }
            if (start == 0) return before
            val base = sequence[start - 1]
            val character = base.symbolCharacter ?: return start - 1
            if (character.isDigit() || character == '.') {
                var first = start - 1
                while (first > 0) {
                    val previous = sequence[first - 1].symbolCharacter ?: break
                    if (!previous.isDigit() && previous != '.') break
                    first -= 1
                }
                return first
            }
            return if (character.isLetter()) start - 1 else before
        }
    }
}
