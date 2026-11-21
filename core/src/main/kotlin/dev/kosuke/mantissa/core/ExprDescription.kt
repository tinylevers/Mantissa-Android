package dev.kosuke.mantissa.core

internal data class Rendered(val text: String, val level: Int) {
    fun wrapped(minimum: Int): String = if (level < minimum) "($text)" else text
}

/** Round-trippable linear text renderer for [Expr]. */
internal object Renderer {
    private object Level {
        const val SUM = 1
        const val PRODUCT = 2
        const val FACTOR = 3
        const val POWER = 4
        const val ATOM = 5
    }

    fun render(expression: Expr): Rendered = when (expression) {
        is Expr.Number -> renderNumber(expression.value)
        is Expr.Constant -> Rendered(expression.constant.symbol, Level.ATOM)
        is Expr.Symbol -> Rendered(expression.name, Level.ATOM)
        is Expr.Sum -> renderSum(expression.terms)
        is Expr.Product -> renderFraction(expression.factors)
        is Expr.Power -> {
            if (expression.exponent.rational?.isNegative == true) {
                renderFraction(listOf(expression))
            } else {
                renderPower(expression.base, expression.exponent)
            }
        }
        is Expr.Function -> renderFunction(expression.function, expression.arguments)
    }

    private fun renderNumber(value: Rational): Rendered = if (value.isInteger) {
        Rendered(value.toString(), if (value.isNegative) Level.SUM else Level.ATOM)
    } else {
        Rendered(value.toString(), if (value.isNegative) Level.SUM else Level.PRODUCT)
    }

    private fun renderSum(terms: List<Expr>): Rendered {
        Presentation.commonDenominator(terms)?.let { (denominator, numerator) ->
            return Rendered("(${render(numerator).text})/$denominator", Level.PRODUCT)
        }
        val sb = StringBuilder()
        Presentation.displayOrder(terms).forEachIndexed { index, term ->
            val (negative, magnitude) = Presentation.splitSign(term)
            val body = render(magnitude).wrapped(Level.PRODUCT)
            if (index == 0) {
                if (negative) sb.append('-')
                sb.append(body)
            } else {
                sb.append(if (negative) " - " else " + ").append(body)
            }
        }
        return Rendered(sb.toString(), Level.SUM)
    }

    private fun renderFraction(factors: List<Expr>): Rendered {
        var coefficient = Rational.ONE
        val numerator = ArrayList<Expr>()
        val denominator = ArrayList<Expr>()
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

        val top = joinFactors(numerator, coefficient.numerator.magnitude)
        val sign = if (coefficient.isNegative) "-" else ""
        if (denominator.isEmpty() && coefficient.denominator.isOne) {
            return Rendered(sign + top, if (coefficient.isNegative) Level.SUM else Level.PRODUCT)
        }

        val hasNumericSum = denominator.any { it is Expr.Sum && it.freeSymbols.isEmpty() }
        if (denominator.size >= 2 && hasNumericSum) {
            val sb = StringBuilder(sign).append(top)
            if (!coefficient.denominator.isOne) {
                sb.append('/').append(coefficient.denominator)
            }
            for (factor in denominator) {
                sb.append('/').append(render(factor).wrapped(Level.POWER))
            }
            return Rendered(sb.toString(), if (coefficient.isNegative) Level.SUM else Level.PRODUCT)
        }

        val bottom = joinFactors(denominator, coefficient.denominator)
        val bottomCount = denominator.size + (if (coefficient.denominator.isOne) 0 else 1)
        val bottomText = if (bottomCount > 1) "($bottom)" else bottom
        return Rendered("$sign$top/$bottomText", if (coefficient.isNegative) Level.SUM else Level.PRODUCT)
    }

    private fun joinFactors(factors: List<Expr>, leading: BigInt): String {
        val pieces = ArrayList<String>()
        if (!leading.isOne || factors.isEmpty()) {
            pieces.add(leading.toString())
        }

        var radicand = BigInt.ONE
        var hasRadical = false
        val others = ArrayList<Expr>()
        for (factor in factors) {
            if (factor is Expr.Power &&
                factor.base is Expr.Number &&
                factor.base.value.isInteger &&
                factor.base.value.signum > 0 &&
                factor.exponent == Expr.fraction(1, 2)
            ) {
                radicand *= factor.base.value.numerator
                hasRadical = true
            } else {
                others.add(factor)
            }
        }

        for (factor in others) {
            if (factor != Expr.I) {
                pieces.add(render(factor).wrapped(Level.FACTOR))
            }
        }
        if (hasRadical) {
            pieces.add(radical(Rendered(radicand.toString(), Level.ATOM)))
        }
        if (others.contains(Expr.I)) {
            pieces.add("i")
        }

        val sb = StringBuilder(pieces[0])
        for (i in 1 until pieces.size) {
            val piece = pieces[i]
            val startsWithName = piece.length > 2 && piece.take(2).all { it.isLetter() } && piece.contains('(')
            val separator = when {
                piece.firstOrNull()?.isDigit() == true -> "·"
                startsWithName && sb.lastOrNull()?.isLetter() == true -> " "
                else -> ""
            }
            sb.append(separator).append(piece)
        }
        return sb.toString()
    }

    private fun renderPower(base: Expr, exponent: Expr): Rendered {
        if (exponent == Expr.fraction(1, 2)) {
            return Rendered(radical(render(base)), Level.ATOM)
        }
        val exponentText = render(exponent)
        val exponentString = if (exponentText.level >= Level.ATOM && exponent.rational?.isNegative != true) {
            exponentText.text
        } else {
            "(${exponentText.text})"
        }
        return Rendered("${render(base).wrapped(Level.ATOM)}^$exponentString", Level.POWER)
    }

    private fun radical(operand: Rendered): String = "√" + operand.wrapped(Level.ATOM)

    private fun renderFunction(function: MathFunction, arguments: List<Expr>): Rendered {
        if (function == MathFunction.Factorial) {
            return Rendered(render(arguments[0]).wrapped(Level.ATOM) + "!", Level.ATOM)
        }
        val list = arguments.joinToString(", ") { render(it).text }
        return Rendered("${function.rawName}($list)", Level.ATOM)
    }
}
