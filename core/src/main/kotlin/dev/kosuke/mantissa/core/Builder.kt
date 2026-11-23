package dev.kosuke.mantissa.core

/** Unit in which angles are typed and inverse trigonometric results are returned. */
enum class AngleUnit {
    Radians,
    Degrees,
}

/**
 * Converts parsed [Syntax] into canonical [Expr], applying [angleUnit] and symbol bindings.
 */
class Builder(
    val angleUnit: AngleUnit = AngleUnit.Radians,
    val environment: MutableMap<String, Quantity> = LinkedHashMap(),
) {
    val matrixNames: Set<String>
        get() = environment.entries.mapNotNullTo(LinkedHashSet()) { (name, value) ->
            if (value is Quantity.MatrixValue) name else null
        }

    fun build(syntax: Syntax): Expr = when (syntax) {
        is Syntax.Number -> Expr.Number(syntax.value)
        is Syntax.Symbol -> {
            val bound = environment[syntax.name]
            when (bound) {
                null -> Expr.Symbol(syntax.name)
                is Quantity.Scalar -> bound.expr
                else -> throw MathException(MathError.Unsupported)
            }
        }
        Syntax.Infinity -> throw MathException(MathError.Domain)
        is Syntax.Constant -> Expr.Constant(syntax.constant)
        is Syntax.Negate -> -build(syntax.operand)
        is Syntax.Binary -> {
            val a = build(syntax.left)
            val b = build(syntax.right)
            when (syntax.op) {
                BinaryOperator.Add -> a + b
                BinaryOperator.Subtract -> a - b
                BinaryOperator.Multiply -> a * b
                BinaryOperator.Divide -> a.dividedBy(b)
                BinaryOperator.Power -> a.raisedTo(b)
            }
        }
        is Syntax.Postfix -> postfix(syntax.op, build(syntax.operand))
        is Syntax.Call -> {
            if (syntax.function.isCalculus) {
                val innerEnv = LinkedHashMap(environment)
                val boundVar = (syntax.arguments.getOrNull(1) as? Syntax.Symbol)?.name
                if (boundVar != null) innerEnv.remove(boundVar)
                Calculus(Builder(angleUnit = angleUnit, environment = innerEnv))
                    .evaluate(syntax.function, syntax.arguments)
            } else {
                val built = syntax.arguments.map { build(it) }
                call(syntax.function, built, syntax.arguments.any { it.mentionsPi })
            }
        }
        is Syntax.Radical -> {
            val value = build(syntax.radicand)
            val builtIndex = syntax.index?.let { build(it) }
            radical(builtIndex, value)
        }
        is Syntax.Matrix -> throw MathException(MathError.Unsupported)
    }

    fun postfix(op: PostfixOperator, value: Expr): Expr = when (op) {
        PostfixOperator.Factorial -> Expr.apply(MathFunction.Factorial, listOf(value))
        PostfixOperator.Percent -> value * Expr.fraction(1, 100)
        PostfixOperator.Degree -> if (angleUnit == AngleUnit.Degrees) value else value * degreesToRadians
    }

    fun radical(index: Expr?, radicand: Expr): Expr =
        if (index == null) radicand.raisedTo(Expr.fraction(1, 2)) else root(radicand, index)

    private fun root(value: Expr, index: Expr): Expr =
        value.raisedTo(Expr.ONE.dividedBy(index))

    fun call(function: FunctionName, x: List<Expr>, argumentMentionsPi: Boolean): Expr = when (function) {
        FunctionName.Sin, FunctionName.Cos, FunctionName.Tan -> {
            val argument = if (angleUnit == AngleUnit.Degrees && !argumentMentionsPi) radiansFromDegrees(x[0]) else x[0]
            Expr.apply(MathFunction.fromRawName(function.rawName)!!, listOf(argument))
        }
        FunctionName.Cot, FunctionName.Sec, FunctionName.Csc -> {
            val argument = if (angleUnit == AngleUnit.Degrees && !argumentMentionsPi) radiansFromDegrees(x[0]) else x[0]
            val sine = Expr.apply(MathFunction.Sin, listOf(argument))
            val cosine = Expr.apply(MathFunction.Cos, listOf(argument))
            when (function) {
                FunctionName.Cot -> cosine.dividedBy(sine)
                FunctionName.Sec -> Expr.ONE.dividedBy(cosine)
                else -> Expr.ONE.dividedBy(sine)
            }
        }
        FunctionName.Asin, FunctionName.Acos, FunctionName.Atan -> {
            if (function == FunctionName.Atan && x.size == 2) {
                inWorkingUnit(angle(x[0], x[1]))
            } else {
                inWorkingUnit(Expr.apply(MathFunction.fromRawName(function.rawName)!!, listOf(x[0])))
            }
        }
        FunctionName.Sinh, FunctionName.Cosh, FunctionName.Tanh,
        FunctionName.Asinh, FunctionName.Acosh, FunctionName.Atanh,
        FunctionName.Ln, FunctionName.Abs, FunctionName.Floor, FunctionName.Ceil, FunctionName.Round,
        FunctionName.Gcd, FunctionName.Lcm, FunctionName.NCr, FunctionName.NPr ->
            Expr.apply(MathFunction.fromRawName(function.rawName)!!, x)
        FunctionName.Log ->
            Expr.apply(MathFunction.Log, listOf(x[0], if (x.size == 2) x[1] else Expr.integer(10)))
        FunctionName.Acot, FunctionName.Asec, FunctionName.Acsc,
        FunctionName.Coth, FunctionName.Sech, FunctionName.Csch,
        FunctionName.Acoth, FunctionName.Asech, FunctionName.Acsch,
        FunctionName.Mod, FunctionName.Min, FunctionName.Max, FunctionName.Sign,
        FunctionName.Re, FunctionName.Im, FunctionName.Conj, FunctionName.Arg ->
            derivedCall(function, x)
        FunctionName.Count, FunctionName.Total, FunctionName.Sumsq, FunctionName.Mean, FunctionName.Median,
        FunctionName.Range, FunctionName.Variance, FunctionName.Stdev, FunctionName.Varp, FunctionName.Stdevp,
        FunctionName.Iqr, FunctionName.Quartile, FunctionName.Percentile,
        FunctionName.Cov, FunctionName.Covp, FunctionName.Corr, FunctionName.Slope, FunctionName.Intercept ->
            statisticsCall(function, scalars = x)
        FunctionName.Binompdf, FunctionName.Binomcdf, FunctionName.Binominv,
        FunctionName.Poissonpdf, FunctionName.Poissoncdf, FunctionName.Poissoninv,
        FunctionName.Geompdf, FunctionName.Geomcdf, FunctionName.Geominv,
        FunctionName.Hyperpdf, FunctionName.Hypercdf,
        FunctionName.Uniformpdf, FunctionName.Uniformcdf, FunctionName.Uniforminv,
        FunctionName.Exponentialpdf, FunctionName.Exponentialcdf, FunctionName.Exponentialinv ->
            Distributions.evaluate(function, x)
        FunctionName.Normalpdf, FunctionName.Normalcdf, FunctionName.Normalinv ->
            Distributions.normal(function, x)
        FunctionName.Tpdf, FunctionName.Tcdf, FunctionName.Tinv,
        FunctionName.Chisqpdf, FunctionName.Chisqcdf, FunctionName.Chisqinv,
        FunctionName.Fpdf, FunctionName.Fcdf, FunctionName.Finv ->
            Distributions.continuous(function, x)
        FunctionName.Erf, FunctionName.Erfc, FunctionName.Probit,
        FunctionName.Gamma, FunctionName.Gammainc, FunctionName.Gammaincinv,
        FunctionName.Betainc, FunctionName.Betaincinv ->
            Expr.apply(MathFunction.fromRawName(function.rawName)!!, x)
        FunctionName.Beta -> {
            val top = Expr.apply(MathFunction.Gamma, listOf(x[0])) * Expr.apply(MathFunction.Gamma, listOf(x[1]))
            top.dividedBy(Expr.apply(MathFunction.Gamma, listOf(x[0] + x[1])))
        }
        FunctionName.Sqrt -> x[0].raisedTo(Expr.fraction(1, 2))
        FunctionName.Cbrt -> x[0].raisedTo(Expr.fraction(1, 3))
        FunctionName.Root -> root(x[0], x[1])
        FunctionName.Exp -> Expr.E.raisedTo(x[0])
        else -> throw MathException(MathError.Unsupported)
    }

    companion object {
        val degreesToRadians: Expr = Expr.fraction(1, 180) * Expr.PI
        val radiansToDegrees: Expr = Expr.integer(180) * makePower(Expr.PI, Expr.MINUS_ONE)

        fun radiansFromDegrees(angle: Expr): Expr =
            if (angle is Expr.Sum) makeSum(angle.terms.map { it * degreesToRadians }) else angle * degreesToRadians
    }
}
