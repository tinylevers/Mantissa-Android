package dev.kosuke.mantissa.core

import kotlin.math.sign

/** Named mathematical constants. */
enum class MathConstant(val symbol: String) {
    Pi("π"),
    E("e"),
    I("i"),
    Infinity("∞"),
}

/** Built-in functions represented in canonical [Expr] nodes (angles are always in radians). */
enum class MathFunction(val rawName: String) {
    Sin("sin"), Cos("cos"), Tan("tan"), Asin("asin"), Acos("acos"), Atan("atan"),
    Sinh("sinh"), Cosh("cosh"), Tanh("tanh"), Asinh("asinh"), Acosh("acosh"), Atanh("atanh"),
    Ln("ln"), Log("log"),
    Abs("abs"), Floor("floor"), Ceil("ceil"), Round("round"),
    Factorial("factorial"),
    Combinations("nCr"), Permutations("nPr"),
    Gcd("gcd"), Lcm("lcm"),
    Erf("erf"), Erfc("erfc"), Probit("probit"),
    Gamma("gamma"), Gammainc("gammainc"), Gammaincinv("gammaincinv"),
    Betainc("betainc"), Betaincinv("betaincinv");

    val magnifiesArgumentError: Boolean
        get() = when (this) {
            Sin, Cos, Tan, Sinh, Cosh, Tanh -> true
            else -> false
        }

    val arity: Int
        get() = when (this) {
            Log, Combinations, Permutations, Gcd, Lcm, Gammainc, Gammaincinv -> 2
            Betainc, Betaincinv -> 3
            else -> 1
        }

    companion object {
        private val byRawName: Map<String, MathFunction> = entries.associateBy { it.rawName }

        fun fromRawName(name: String): MathFunction? = byRawName[name]
    }
}

/**
 * Canonical exact mathematical expression.
 */
sealed class Expr {
    data class Number(val value: Rational) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Constant(val constant: MathConstant) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Symbol(val name: String) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Sum(val terms: List<Expr>) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Product(val factors: List<Expr>) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Power(val base: Expr, val exponent: Expr) : Expr() {
        override fun toString(): String = super.toString()
    }
    data class Function(val function: MathFunction, val arguments: List<Expr>) : Expr() {
        override fun toString(): String = super.toString()
    }

    val rational: Rational? get() = (this as? Number)?.value
    val isZero: Boolean get() = rational?.isZero == true
    val isOne: Boolean get() = rational == Rational.ONE

    val freeSymbols: Set<String>
        get() = when (this) {
            is Number, is Constant -> emptySet()
            is Symbol -> setOf(name)
            is Sum -> buildSet { terms.forEach { addAll(it.freeSymbols) } }
            is Product -> buildSet { factors.forEach { addAll(it.freeSymbols) } }
            is Function -> buildSet { arguments.forEach { addAll(it.freeSymbols) } }
            is Power -> base.freeSymbols + exponent.freeSymbols
        }

    val containsImaginaryUnit: Boolean
        get() = when (this) {
            is Constant -> constant == MathConstant.I
            is Number, is Symbol -> false
            is Sum -> terms.any { it.containsImaginaryUnit }
            is Product -> factors.any { it.containsImaginaryUnit }
            is Function -> arguments.any { it.containsImaginaryUnit }
            is Power -> base.containsImaginaryUnit || exponent.containsImaginaryUnit
        }

    val containsInfinity: Boolean
        get() = when (this) {
            is Constant -> constant == MathConstant.Infinity
            is Number, is Symbol -> false
            is Sum -> terms.any { it.containsInfinity }
            is Product -> factors.any { it.containsInfinity }
            is Function -> arguments.any { it.containsInfinity }
            is Power -> base.containsInfinity || exponent.containsInfinity
        }

    val nodeCount: Int
        get() = when (this) {
            is Number, is Constant, is Symbol -> 1
            is Sum -> 1 + terms.sumOf { it.nodeCount }
            is Product -> 1 + factors.sumOf { it.nodeCount }
            is Function -> 1 + arguments.sumOf { it.nodeCount }
            is Power -> 1 + base.nodeCount + exponent.nodeCount
        }

    private val rank: Int
        get() = when (this) {
            is Number -> 0
            is Constant -> 1
            is Symbol -> 2
            is Power -> 3
            is Function -> 4
            is Product -> 5
            is Sum -> 6
        }

    override fun toString(): String = Renderer.render(this).text

    companion object {
        val ZERO: Expr = Number(Rational.ZERO)
        val ONE: Expr = Number(Rational.ONE)
        val MINUS_ONE: Expr = Number(Rational(-1))
        val PI: Expr = Constant(MathConstant.Pi)
        val E: Expr = Constant(MathConstant.E)
        val I: Expr = Constant(MathConstant.I)
        val INFINITY: Expr = Constant(MathConstant.Infinity)

        fun integer(value: Int): Expr = Number(Rational(value))
        fun integer(value: Long): Expr = Number(Rational(value))
        fun fraction(numerator: Int, denominator: Int): Expr = Number(Rational(numerator, denominator))
        fun fraction(numerator: Long, denominator: Long): Expr = Number(Rational(numerator, denominator))

        internal fun compare(lhs: Expr, rhs: Expr): Int {
            val rankCompare = lhs.rank.compareTo(rhs.rank)
            if (rankCompare != 0) return rankCompare
            return when {
                lhs is Number && rhs is Number -> lhs.value.compareTo(rhs.value).sign
                lhs is Constant && rhs is Constant -> lhs.constant.ordinal.compareTo(rhs.constant.ordinal).sign
                lhs is Symbol && rhs is Symbol -> lhs.name.compareTo(rhs.name).sign
                lhs is Power && rhs is Power -> {
                    val first = compare(lhs.base, rhs.base)
                    if (first != 0) first else compare(lhs.exponent, rhs.exponent)
                }
                lhs is Function && rhs is Function -> {
                    if (lhs.function != rhs.function) {
                        lhs.function.rawName.compareTo(rhs.function.rawName).sign
                    } else {
                        compareLists(lhs.arguments, rhs.arguments)
                    }
                }
                lhs is Product && rhs is Product -> compareLists(lhs.factors, rhs.factors)
                lhs is Sum && rhs is Sum -> compareLists(lhs.terms, rhs.terms)
                else -> 0
            }
        }

        private fun compareLists(a: List<Expr>, b: List<Expr>): Int {
            val count = minOf(a.size, b.size)
            for (i in 0 until count) {
                val order = compare(a[i], b[i])
                if (order != 0) return order
            }
            return a.size.compareTo(b.size).sign
        }

        internal fun sorted(items: List<Expr>): List<Expr> =
            items.sortedWith { a, b -> compare(a, b) }
    }
}
