package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test

class ParserTests {
    private val x = Syntax.Symbol("x")
    private val y = Syntax.Symbol("y")
    private fun n(value: Int): Syntax = Syntax.Number(Rational(value))

    private fun parse(text: String): Syntax = when (val stmt = Parser.parse(text)) {
        is Statement.Expression -> stmt.syntax
        else -> fail("'$text' did not parse as a plain expression: $stmt")
    }

    private fun parseError(text: String): ParseError? = try {
        Parser.parse(text)
        null
    } catch (e: ParseException) {
        e.error
    }

    @Test
    fun precedence() {
        assertEquals(Syntax.Binary(BinaryOperator.Add, n(1), Syntax.Binary(BinaryOperator.Multiply, n(2), n(3))), parse("1+2*3"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Binary(BinaryOperator.Add, n(1), n(2)), n(3)), parse("(1+2)*3"))
        assertEquals(Syntax.Binary(BinaryOperator.Divide, Syntax.Binary(BinaryOperator.Divide, n(6), n(3)), n(2)), parse("6/3/2"))
        assertEquals(Syntax.Binary(BinaryOperator.Subtract, Syntax.Binary(BinaryOperator.Subtract, n(1), n(2)), n(3)), parse("1-2-3"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, n(2), Syntax.Binary(BinaryOperator.Power, n(3), n(2))), parse("2^3^2"))
        assertEquals(Syntax.Negate(Syntax.Binary(BinaryOperator.Power, x, n(2))), parse("-x^2"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, n(2), Syntax.Negate(n(3))), parse("2^-3"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Negate(n(3))), parse("2*-3"))
        assertEquals(Syntax.Negate(Syntax.Negate(x)), parse("--x"))
        assertEquals(x, parse("+x"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Binary(BinaryOperator.Power, x, n(2)), y), parse("x^2y"))
    }

    @Test
    fun implicitMultiplication() {
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), x), parse("2x"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Binary(BinaryOperator.Power, x, n(2))), parse("2x^2"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, x, y), parse("xy"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Binary(BinaryOperator.Divide, n(1), n(2)), x), parse("1/2x"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Binary(BinaryOperator.Add, x, n(1))), parse("2(x+1)"))
        assertEquals(
            Syntax.Binary(
                BinaryOperator.Multiply,
                Syntax.Binary(BinaryOperator.Add, x, n(1)),
                Syntax.Binary(BinaryOperator.Subtract, x, n(1)),
            ),
            parse("(x+1)(x-1)"),
        )
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Constant(MathConstant.Pi)), parse("2π"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(3), Syntax.Constant(MathConstant.E)), parse("3e"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Binary(BinaryOperator.Multiply, x, y), Syntax.Symbol("z")), parse("xyz"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, n(2), x), parse("2 x"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Constant(MathConstant.Pi), Syntax.Constant(MathConstant.E)), parse("pie"))
    }

    @Test
    fun functionCalls() {
        assertEquals(Syntax.Call(FunctionName.Sin, listOf(x)), parse("sin(x)"))
        assertEquals(Syntax.Call(FunctionName.Sin, listOf(x)), parse("sinx"))
        assertEquals(Syntax.Call(FunctionName.Sin, listOf(x)), parse("sin x"))
        assertEquals(Syntax.Call(FunctionName.Sin, listOf(Syntax.Binary(BinaryOperator.Power, x, n(2)))), parse("sin x^2"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Call(FunctionName.Sin, listOf(n(2))), x), parse("sin 2x"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, Syntax.Call(FunctionName.Sin, listOf(x)), n(2)), parse("sin(x)^2"))
        assertEquals(
            Syntax.Binary(BinaryOperator.Multiply, Syntax.Call(FunctionName.Sin, listOf(x)), Syntax.Call(FunctionName.Cos, listOf(x))),
            parse("sin(x)cos(x)"),
        )
        assertEquals(Syntax.Call(FunctionName.Log, listOf(n(8), n(2))), parse("log(8, 2)"))
        assertEquals(Syntax.Call(FunctionName.Log, listOf(n(8))), parse("log(8)"))
        assertEquals(Syntax.Call(FunctionName.NCr, listOf(n(5), n(2))), parse("nCr(5,2)"))
        assertEquals(Syntax.Call(FunctionName.Asin, listOf(x)), parse("arcsin(x)"))
        assertEquals(Syntax.Call(FunctionName.Atan, listOf(x)), parse("arctan x"))
        assertEquals(Syntax.Binary(BinaryOperator.Add, Syntax.Call(FunctionName.Ln, listOf(x)), n(1)), parse("ln x + 1"))
        assertEquals(Syntax.Call(FunctionName.Sin, listOf(Syntax.Negate(x))), parse("sin -x"))
    }

    @Test
    fun radicals() {
        assertEquals(Syntax.Radical(null, n(2)), parse("√2"))
        assertEquals(Syntax.Binary(BinaryOperator.Multiply, Syntax.Radical(null, n(2)), x), parse("√2x"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, Syntax.Radical(null, x), n(2)), parse("√x^2"))
        assertEquals(Syntax.Radical(null, Syntax.Binary(BinaryOperator.Add, x, n(1))), parse("√(x+1)"))
        assertEquals(Syntax.Radical(null, Syntax.Radical(null, n(2))), parse("√√2"))
        assertEquals(Syntax.Radical(n(3), n(8)), parse("∛8"))
        assertEquals(Syntax.Radical(null, Syntax.Negate(n(4))), parse("√-4"))
        assertEquals(Syntax.Call(FunctionName.Sqrt, listOf(n(2))), parse("sqrt(2)"))
        assertEquals(Syntax.Call(FunctionName.Root, listOf(n(8), n(3))), parse("root(8,3)"))
    }

    @Test
    fun postfix() {
        assertEquals(Syntax.Postfix(PostfixOperator.Factorial, n(5)), parse("5!"))
        assertEquals(Syntax.Negate(Syntax.Postfix(PostfixOperator.Factorial, n(3))), parse("-3!"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, Syntax.Postfix(PostfixOperator.Factorial, Syntax.Symbol("n")), n(2)), parse("n!^2"))
        assertEquals(Syntax.Postfix(PostfixOperator.Factorial, Syntax.Binary(BinaryOperator.Add, Syntax.Symbol("n"), n(1))), parse("(n+1)!"))
        assertEquals(Syntax.Postfix(PostfixOperator.Factorial, Syntax.Postfix(PostfixOperator.Factorial, n(3))), parse("3!!"))
        assertEquals(Syntax.Postfix(PostfixOperator.Percent, n(50)), parse("50%"))
        assertEquals(Syntax.Postfix(PostfixOperator.Degree, n(30)), parse("30°"))
        assertEquals(Syntax.Binary(BinaryOperator.Add, n(200), Syntax.Postfix(PostfixOperator.Percent, n(10))), parse("200+10%"))
    }

    @Test
    fun bars() {
        assertEquals(Syntax.Call(FunctionName.Abs, listOf(x)), parse("|x|"))
        assertEquals(
            Syntax.Binary(BinaryOperator.Multiply, Syntax.Call(FunctionName.Abs, listOf(x)), Syntax.Call(FunctionName.Abs, listOf(y))),
            parse("|x||y|"),
        )
        assertEquals(
            Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Call(FunctionName.Abs, listOf(Syntax.Binary(BinaryOperator.Subtract, x, n(1))))),
            parse("2|x-1|"),
        )
        assertEquals(Syntax.Call(FunctionName.Abs, listOf(Syntax.Negate(n(5)))), parse("|-5|"))
    }

    @Test
    fun numbers() {
        assertEquals(Syntax.Number(Rational(3, 2)), parse("1.5"))
        assertEquals(Syntax.Number(Rational(1, 2)), parse(".5"))
        assertEquals(n(5), parse("5."))
        assertEquals(n(1500), parse("1.5E3"))
        assertEquals(Syntax.Number(Rational(1, 50)), parse("2E-2"))
        assertEquals(n(100), parse("1E+2"))
        assertEquals(
            Syntax.Binary(BinaryOperator.Multiply, Syntax.Binary(BinaryOperator.Multiply, n(2), Syntax.Constant(MathConstant.E)), n(3)),
            parse("2e3"),
        )
        assertEquals(Syntax.Binary(BinaryOperator.Power, x, n(2)), parse("x²"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, x, n(10)), parse("x¹⁰"))
        assertEquals(Syntax.Binary(BinaryOperator.Power, x, Syntax.Negate(n(1))), parse("x⁻¹"))
        assertEquals(n(123), parse("１２３"))
        assertEquals(Syntax.Number(Rational(7, 2)), parse("３．５"))
        assertEquals(Syntax.Binary(BinaryOperator.Add, Syntax.Number(Rational(1, 10)), Syntax.Number(Rational(1, 5))), parse("0.1+0.2"))
    }

    @Test
    fun relationsAndSystems() {
        fun chain(text: String): RelationChain = when (val stmt = Parser.parse(text)) {
            is Statement.Relation -> stmt.chain
            else -> fail("'$text' is not a relation: $stmt")
        }

        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.Equal, n(3)))), chain("x=3"))
        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.Equal, n(3)))), chain("x==3"))
        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.NotEqual, n(2)))), chain("x≠2"))
        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.NotEqual, n(2)))), chain("x != 2"))
        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.LessOrEqual, n(3)))), chain("x<=3"))
        assertEquals(RelationChain(x, listOf(RelationLink(RelationOperator.GreaterOrEqual, n(3)))), chain("x≥3"))
        assertEquals(
            RelationChain(n(1), listOf(RelationLink(RelationOperator.Less, x), RelationLink(RelationOperator.LessOrEqual, n(5)))),
            chain("1<x≤5"),
        )
        assertEquals(
            RelationChain(
                Syntax.Binary(BinaryOperator.Add, Syntax.Binary(BinaryOperator.Multiply, n(2), x), n(1)),
                listOf(RelationLink(RelationOperator.Equal, Syntax.Binary(BinaryOperator.Subtract, x, n(4)))),
            ),
            chain("2x+1=x-4"),
        )

        val sys1 = Parser.parse("x+y=3, x-y=1") as? Statement.System ?: fail("not a system")
        assertEquals(2, sys1.parts.size)
        val sys2 = Parser.parse("x=1\ny=2\n") as? Statement.System ?: fail("line breaks not a system")
        assertEquals(2, sys2.parts.size)
        val sys3 = Parser.parse("a=1; b=2") as? Statement.System ?: fail("semicolons not a system")
        assertEquals(2, sys3.parts.size)
    }

    @Test
    fun errors() {
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken(")"), 0), parseError(")"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken("×"), 2), parseError("1+*"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedEnd, 2), parseError("1+"))
        assertEquals(ParseError(ParseErrorReason.MissingClosingParenthesis, 4), parseError("(1+2"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken(")"), 3), parseError("1+2)"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedEnd, 3), parseError("sin"))
        assertEquals(ParseError(ParseErrorReason.WrongArgumentCount("sin", "1"), 0), parseError("sin()"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken("0.3"), 3), parseError("1.2.3"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken("3"), 2), parseError("2 3"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedCharacter('$'), 2), parseError("x $ y"))
        assertEquals(ParseError(ParseErrorReason.UnexpectedEnd, 4), parseError("x = "))
        assertEquals(ParseError(ParseErrorReason.Empty, 0), parseError("  "))
        assertEquals(ParseError(ParseErrorReason.UnexpectedToken("^"), 0), parseError("^2"))
        assertEquals(ParseError(ParseErrorReason.WrongArgumentCount("sin", "1"), 0), parseError("sin(1,2)"))
    }
}
