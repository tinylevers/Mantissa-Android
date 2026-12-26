package dev.kosuke.mantissa.core

import kotlin.math.abs

/**
 * Lays out exact [Expr], [Matrix], [BigDecimal], [ComplexDecimal], and [Factorization] answers as [MathNode] trees.
 *
 * `parserText` of what comes out reads back, through the parser and in the angle unit it was written for, as the expression
 * it was made from.
 */
object Typesetter {
    private val unit: ThreadLocal<AngleUnit> = ThreadLocal.withInitial { AngleUnit.Radians }

    /**
     * Runs [body] with answers written for [angleUnit]. An [Expr] keeps every angle in radians; in degrees it is rewritten
     * before it is laid out (see [writtenInDegrees]), so that what is shown reads back as the same thing in degrees.
     */
    fun <T> writingFor(angleUnit: AngleUnit, body: () -> T): T {
        val previous = unit.get()!!
        unit.set(angleUnit)
        return try {
            body()
        } finally {
            unit.set(previous)
        }
    }

    private fun written(expression: Expr): Expr =
        if (unit.get() == AngleUnit.Degrees) expression.writtenInDegrees() else expression

    fun nodes(expression: Expr): List<MathNode> = typeset(written(expression)).nodes

    fun nodes(matrix: Matrix): List<MathNode> = listOf(
        MathNode.Matrix(
            rows = matrix.rowCount,
            columns = matrix.columnCount,
            cells = matrix.entries.map { nodes(it) },
        ),
    )

    fun nodes(matrix: Matrix, decimals: List<BigDecimal>, significantDigits: Int): List<MathNode> {
        require(decimals.size == matrix.entries.size) {
            "Decimal count ${decimals.size} does not match matrix entry count ${matrix.entries.size}"
        }
        require(significantDigits >= 1) { "Significant digits must be at least 1" }
        return listOf(
            MathNode.Matrix(
                rows = matrix.rowCount,
                columns = matrix.columnCount,
                cells = decimals.map { nodes(it, significantDigits) },
            ),
        )
    }

    fun nodes(decimal: BigDecimal, significantDigits: Int): List<MathNode> {
        val rounded = decimal.roundedToSignificantDigits(significantDigits)
        if (rounded.isZero) return listOf(MathNode.Symbol("0"))
        val digits = rounded.significand.magnitude.toString()
        val scientificExponent = rounded.exponent.toLong() + digits.length.toLong() - 1L
        val sign = if (rounded.isNegative) listOf(MathNode.Symbol("−")) else emptyList()

        if (scientificExponent in -6L..15L) {
            val text = when {
                rounded.exponent >= 0 -> digits + "0".repeat(rounded.exponent)
                scientificExponent >= 0L -> {
                    val split = digits.length + rounded.exponent
                    digits.substring(0, split) + "." + digits.substring(split)
                }
                else -> "0." + "0".repeat((-scientificExponent - 1L).toInt()) + digits
            }
            return sign + text.map { MathNode.Symbol(it.toString()) }
        }

        val mantissa = if (digits.length == 1) digits else digits.substring(0, 1) + "." + digits.substring(1)
        val exponentSign = if (scientificExponent < 0L) listOf(MathNode.Symbol("−")) else emptyList()
        val exponentDigits = abs(scientificExponent).toString().map { MathNode.Symbol(it.toString()) }
        return sign +
            mantissa.map { MathNode.Symbol(it.toString()) } +
            listOf(MathNode.Symbol("×"), MathNode.Symbol("1"), MathNode.Symbol("0")) +
            listOf(MathNode.Superscript(exponentSign + exponentDigits))
    }

    fun nodes(value: ComplexDecimal, significantDigits: Int): List<MathNode> {
        val real = value.real.roundedToSignificantDigits(significantDigits)
        val imaginary = value.imaginary.roundedToSignificantDigits(significantDigits)
        val unit = MathNode.Symbol("i")
        val imaginaryNodes = mutableListOf<MathNode>()
        if (!imaginary.isZero) {
            if (imaginary.magnitude != BigDecimal(1)) {
                imaginaryNodes.addAll(nodes(imaginary.magnitude, significantDigits))
            }
            imaginaryNodes.add(unit)
        }
        if (real.isZero) {
            val sign = if (imaginary.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
            return sign + if (imaginary.isZero) listOf(MathNode.Symbol("0")) else imaginaryNodes
        }
        val realNodes = nodes(real, significantDigits)
        if (imaginary.isZero) return realNodes
        return realNodes + MathNode.Symbol(if (imaginary.isNegative) "−" else "+") + imaginaryNodes
    }

    fun nodes(factorization: Factorization): List<MathNode> {
        fun product(
            factors: List<Factorization.Factor>,
            leading: BigInt?,
            signed: Boolean = false,
        ): List<MathNode> {
            val nodes = mutableListOf<MathNode>()
            if (leading != null && (!leading.isOne || factors.isEmpty())) {
                nodes.addAll(digits(leading))
            }
            for (factor in factors) {
                val alone = factors.size == 1 && factor.power == 1 && (leading?.isOne != false) && !signed
                val minimum = if (factor.power > 1) Level.ATOM else Level.FACTOR
                val basePiece = typeset(written(factor.base))
                nodes.addAll(if (alone) basePiece.nodes else basePiece.wrapped(minimum))
                if (factor.power > 1) {
                    nodes.add(MathNode.Superscript(digits(BigInt(factor.power))))
                }
            }
            return nodes.toList()
        }

        val coefficient = factorization.coefficient
        val sign = if (coefficient.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        if (factorization.denominator.isEmpty() && coefficient.denominator.isOne) {
            return sign + product(
                factorization.numerator,
                leading = coefficient.numerator.magnitude,
                signed = sign.isNotEmpty(),
            )
        }
        val top = product(factorization.numerator, leading = coefficient.numerator.magnitude)
        val bottom = product(factorization.denominator, leading = coefficient.denominator)
        return sign + MathNode.Fraction(numerator = top, denominator = bottom)
    }

    private object Level {
        const val SUM = 1
        const val PRODUCT = 2
        const val FACTOR = 3
        const val POWER = 4
        const val ATOM = 5
    }

    private data class Piece(val nodes: List<MathNode>, val level: Int) {
        fun wrapped(minimum: Int): List<MathNode> =
            if (level < minimum) listOf(MathNode.Group(nodes)) else nodes
    }

    private fun digits(value: BigInt): List<MathNode> =
        value.magnitude.toString().map { MathNode.Symbol(it.toString()) }

    private fun typeset(expression: Expr): Piece = when (expression) {
        is Expr.Number -> number(expression.value)
        is Expr.Constant -> Piece(listOf(MathNode.Symbol(expression.constant.symbol)), Level.ATOM)
        is Expr.Symbol -> Piece(listOf(MathNode.Symbol(expression.name)), Level.ATOM)
        is Expr.Sum -> sum(expression.terms)
        is Expr.Product -> fraction(expression.factors)
        is Expr.Power -> {
            if (expression.exponent.rational?.isNegative == true) {
                fraction(listOf(expression))
            } else {
                power(expression.base, expression.exponent)
            }
        }
        is Expr.Function -> call(expression.function, expression.arguments)
    }

    private fun number(value: Rational): Piece {
        val sign = if (value.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        if (value.isInteger) {
            return Piece(sign + digits(value.numerator), if (value.isNegative) Level.SUM else Level.ATOM)
        }
        val stacked = MathNode.Fraction(numerator = digits(value.numerator), denominator = digits(value.denominator))
        return Piece(sign + stacked, if (value.isNegative) Level.SUM else Level.PRODUCT)
    }

    private fun sum(terms: List<Expr>): Piece {
        Presentation.commonDenominator(terms)?.let { (denominator, numerator) ->
            val stacked = MathNode.Fraction(numerator = typeset(numerator).nodes, denominator = digits(denominator))
            return Piece(listOf(stacked), Level.PRODUCT)
        }
        val nodes = mutableListOf<MathNode>()
        for ((index, term) in Presentation.displayOrder(terms).withIndex()) {
            val (negative, magnitude) = Presentation.splitSign(term)
            val body = typeset(magnitude).wrapped(Level.PRODUCT)
            if (index == 0) {
                if (negative) nodes.add(MathNode.Symbol("−"))
                nodes.addAll(body)
            } else {
                nodes.add(MathNode.Symbol(if (negative) "−" else "+"))
                nodes.addAll(body)
            }
        }
        return Piece(nodes.toList(), Level.SUM)
    }

    private fun fraction(factors: List<Expr>): Piece {
        var coefficient = Rational.ONE
        var numerator = mutableListOf<Expr>()
        val denominator = mutableListOf<Expr>()
        for (factor in factors) {
            when (factor) {
                is Expr.Number -> coefficient *= factor.value
                is Expr.Power -> {
                    val number = factor.exponent.rational
                    if (number != null && number.isNegative) {
                        denominator.add(
                            if (number == Rational(-1)) factor.base else Expr.Power(factor.base, Expr.Number(-number)),
                        )
                    } else {
                        numerator.add(factor)
                    }
                }
                else -> numerator.add(factor)
            }
        }

        // Flip a lone numerator sum without roots when that strictly lowers minus signs (or eliminates a leading minus).
        if (denominator.isNotEmpty() && numerator.size == 1 && coefficient.numerator.magnitude.isOne) {
            val sumExpr = numerator[0] as? Expr.Sum
            if (sumExpr != null && sumExpr.terms.none { it.hasRoot }) {
                val flipped = sumExpr.terms.map { makeProduct(listOf(Expr.MINUS_ONE, it)) }
                val keptNegatives = sumExpr.terms.count { Presentation.splitSign(it).first }
                val flippedNegatives = flipped.count { Presentation.splitSign(it).first }
                if (flippedNegatives < keptNegatives || (flippedNegatives == keptNegatives && coefficient.isNegative)) {
                    numerator = mutableListOf(makeSum(flipped))
                    coefficient = -coefficient
                }
            }
        }

        val sign = if (coefficient.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        val level = if (coefficient.isNegative) Level.SUM else Level.PRODUCT
        val isFraction = !(denominator.isEmpty() && coefficient.denominator.isOne)
        val top = if (isFraction && numerator.size == 1 && coefficient.numerator.magnitude.isOne) {
            typeset(numerator[0]).nodes
        } else {
            join(numerator, leading = coefficient.numerator.magnitude)
        }
        if (!isFraction) return Piece(sign + top, level)

        val hasNumericSum = denominator.any { it is Expr.Sum && it.freeSymbols.isEmpty() }
        if (denominator.size >= 2 && hasNumericSum) {
            var chain = top
            if (!coefficient.denominator.isOne) {
                chain = listOf(MathNode.Fraction(numerator = chain, denominator = digits(coefficient.denominator)))
            }
            for (factor in denominator) {
                chain = listOf(MathNode.Fraction(numerator = chain, denominator = typeset(factor).nodes))
            }
            return Piece(sign + chain, level)
        }
        val bottom = if (denominator.size == 1 && coefficient.denominator.isOne) {
            typeset(denominator[0]).nodes
        } else {
            join(denominator, leading = coefficient.denominator)
        }
        return Piece(sign + MathNode.Fraction(numerator = top, denominator = bottom), level)
    }

    private fun join(factors: List<Expr>, leading: BigInt): List<MathNode> {
        val pieces = mutableListOf<List<MathNode>>()
        if (!leading.isOne || factors.isEmpty()) {
            pieces.add(digits(leading))
        }

        var radicand = BigInt.ONE
        var hasRadical = false
        val others = mutableListOf<Expr>()
        val half = Rational(1, 2)
        for (factor in factors) {
            if (factor is Expr.Power &&
                factor.base is Expr.Number &&
                factor.base.value.isInteger &&
                factor.base.value.signum > 0 &&
                factor.exponent.rational == half
            ) {
                radicand *= factor.base.value.numerator
                hasRadical = true
            } else {
                others.add(factor)
            }
        }
        for (factor in displayOrder(others)) {
            if (factor != Expr.I) {
                pieces.add(typeset(factor).wrapped(Level.FACTOR))
            }
        }
        if (hasRadical) {
            pieces.add(listOf(MathNode.Radical(index = null, radicand = digits(radicand))))
        }
        if (others.contains(Expr.I)) {
            pieces.add(listOf(MathNode.Symbol("i")))
        }

        if (pieces.isEmpty()) return emptyList()
        val nodes = pieces[0].toMutableList()
        for (piece in pieces.drop(1)) {
            val first = piece.firstOrNull()?.symbolCharacter
            if (first != null && first.isDigit()) {
                nodes.add(MathNode.Symbol("×"))
            }
            nodes.addAll(piece)
        }
        return nodes.toList()
    }

    private fun displayOrder(factors: List<Expr>): List<Expr> {
        fun rank(factor: Expr): Int = when (factor) {
            is Expr.Number, is Expr.Constant -> 0
            is Expr.Symbol -> 1
            is Expr.Power -> when (factor.base) {
                is Expr.Symbol -> 1
                is Expr.Sum -> 2
                else -> 3
            }
            is Expr.Sum, is Expr.Product -> 2
            is Expr.Function -> {
                if (factor.function == MathFunction.Abs && factor.arguments.firstOrNull() is Expr.Symbol) 1
                else if (factor.function == MathFunction.Abs) 2
                else 4
            }
        }

        fun name(factor: Expr): String = when (factor) {
            is Expr.Symbol -> factor.name
            is Expr.Power -> (factor.base as? Expr.Symbol)?.name ?: ""
            is Expr.Function -> {
                if (factor.function == MathFunction.Abs) {
                    (factor.arguments.firstOrNull() as? Expr.Symbol)?.name ?: ""
                } else {
                    ""
                }
            }
            else -> ""
        }

        return factors.withIndex()
            .sortedWith { a, b ->
                val rankCmp = rank(a.value).compareTo(rank(b.value))
                if (rankCmp != 0) return@sortedWith rankCmp
                val nameCmp = name(a.value).compareTo(name(b.value))
                if (nameCmp != 0) return@sortedWith nameCmp
                a.index.compareTo(b.index)
            }
            .map { it.value }
    }

    private fun power(base: Expr, exponent: Expr): Piece {
        if (exponent == Expr.fraction(1, 2)) {
            return Piece(listOf(MathNode.Radical(index = null, radicand = typeset(base).nodes)), Level.ATOM)
        }
        val baseNodes = typeset(base).wrapped(Level.ATOM)
        return Piece(baseNodes + MathNode.Superscript(typeset(exponent).nodes), Level.POWER)
    }

    private fun call(function: MathFunction, arguments: List<Expr>): Piece = when (function) {
        MathFunction.Factorial -> {
            Piece(typeset(arguments[0]).wrapped(Level.ATOM) + MathNode.Symbol("!"), Level.ATOM)
        }
        MathFunction.Abs -> {
            Piece(listOf(MathNode.Absolute(typeset(arguments[0]).nodes)), Level.ATOM)
        }
        MathFunction.Log -> {
            if (arguments.size == 2 && arguments[1] != Expr.integer(10)) {
                Piece(
                    listOf(MathNode.Logarithm(base = typeset(arguments[1]).nodes, argument = typeset(arguments[0]).nodes)),
                    Level.ATOM,
                )
            } else {
                Piece(listOf(MathNode.Function("log", typeset(arguments[0]).nodes)), Level.ATOM)
            }
        }
        else -> {
            val list = mutableListOf<MathNode>()
            for ((index, argument) in arguments.withIndex()) {
                if (index > 0) list.add(MathNode.Symbol(","))
                list.addAll(typeset(argument).nodes)
            }
            Piece(listOf(MathNode.Function(function.rawName, list.toList())), Level.ATOM)
        }
    }
}
