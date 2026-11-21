package dev.kosuke.mantissa.core

/**
 * Deterministic random [Syntax] tree generator matching iOS Mantissa's `SyntaxGenerator.swift`.
 */
class SyntaxGenerator(
    seed: ULong,
    var includesUnknown: Boolean = false,
    var includesDerivedFunctions: Boolean = false,
    var includesPiWithUnknown: Boolean = false,
) {
    private val random = SplitMix64(seed)

    fun nextInt(range: IntRange): Int {
        val span = (range.last - range.first + 1).toULong()
        return (random.next() % span).toInt() + range.first
    }

    fun leaf(): Syntax = when (nextInt(0..9)) {
        in 0..3 -> Syntax.Number(Rational(nextInt(0..12)))
        4 -> Syntax.Number(
            Rational.parseDecimal(listOf("0.5", "2.25", "0.1", "1.5", "3.75", "0.125")[nextInt(0..5)])!!,
        )
        5 -> {
            if (includesUnknown && includesPiWithUnknown && nextInt(0..1) == 0) Syntax.Constant(MathConstant.Pi)
            else if (includesUnknown) Syntax.Symbol("x") else Syntax.Constant(MathConstant.Pi)
        }
        6 -> Syntax.Constant(MathConstant.E)
        7 -> Syntax.Number(Rational(nextInt(1..5), nextInt(2..7)))
        else -> if (includesUnknown && nextInt(0..1) == 0) Syntax.Symbol("x") else Syntax.Number(Rational(nextInt(1..30)))
    }

    fun unitInterval(): Syntax = Syntax.Number(Rational(nextInt(-8..8), 8))

    fun exponent(): Syntax = when (nextInt(0..7)) {
        0 -> Syntax.Number(Rational(-1))
        1 -> Syntax.Number(Rational(2))
        2 -> Syntax.Number(Rational(3))
        3 -> Syntax.Number(Rational(1, 2))
        4 -> Syntax.Number(Rational(1, 3))
        5 -> Syntax.Number(Rational(2, 3))
        6 -> Syntax.Number(Rational(3, 2))
        else -> Syntax.Number(Rational(nextInt(-3..4)))
    }

    fun make(depth: Int): Syntax {
        if (depth == 0 || nextInt(0..3) == 0) return leaf()
        val child = depth - 1
        return when (nextInt(0..(if (includesDerivedFunctions) 20 else 16))) {
            0 -> Syntax.Negate(make(child))
            1, 2 -> Syntax.Binary(BinaryOperator.Add, make(child), make(child))
            3 -> Syntax.Binary(BinaryOperator.Subtract, make(child), make(child))
            4, 5 -> Syntax.Binary(BinaryOperator.Multiply, make(child), make(child))
            6 -> Syntax.Binary(BinaryOperator.Divide, make(child), make(child))
            7 -> Syntax.Binary(BinaryOperator.Power, make(child), exponent())
            8 -> Syntax.Radical(null, make(child))
            9 -> Syntax.Call(FunctionName.Sqrt, listOf(make(child)))
            10 -> Syntax.Call(
                listOf(FunctionName.Sin, FunctionName.Cos, FunctionName.Tan, FunctionName.Cot, FunctionName.Sec, FunctionName.Csc)[nextInt(0..5)],
                listOf(make(child)),
            )
            11 -> Syntax.Call(
                listOf(FunctionName.Asin, FunctionName.Acos, FunctionName.Atan)[nextInt(0..2)],
                listOf(unitInterval()),
            )
            12 -> Syntax.Call(
                listOf(FunctionName.Ln, FunctionName.Abs, FunctionName.Exp)[nextInt(0..2)],
                listOf(make(child)),
            )
            13 -> Syntax.Call(FunctionName.Log, listOf(make(child)))
            14 -> Syntax.Postfix(PostfixOperator.Factorial, Syntax.Number(Rational(nextInt(0..8))))
            15 -> Syntax.Call(
                listOf(FunctionName.Sinh, FunctionName.Cosh, FunctionName.Tanh, FunctionName.Atan)[nextInt(0..3)],
                listOf(make(child)),
            )
            17 -> Syntax.Call(
                listOf(FunctionName.Mod, FunctionName.Min, FunctionName.Max)[nextInt(0..2)],
                listOf(make(child), make(child)),
            )
            18 -> Syntax.Call(FunctionName.Sign, listOf(make(child)))
            19 -> Syntax.Call(
                listOf(FunctionName.Acot, FunctionName.Asec, FunctionName.Acsc)[nextInt(0..2)],
                listOf(make(child)),
            )
            20 -> Syntax.Call(
                listOf(
                    FunctionName.Coth, FunctionName.Sech, FunctionName.Csch,
                    FunctionName.Acoth, FunctionName.Asech, FunctionName.Acsch,
                )[nextInt(0..5)],
                listOf(make(child)),
            )
            else -> Syntax.Call(FunctionName.Root, listOf(make(child), Syntax.Number(Rational(nextInt(2..4)))))
        }
    }
}
