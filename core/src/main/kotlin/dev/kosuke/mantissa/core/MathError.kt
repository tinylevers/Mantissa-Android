package dev.kosuke.mantissa.core

/**
 * Why a calculation has no result. Higher layers map these to localized user-facing messages.
 */
enum class MathError {
    /** A division by zero, such as `1 / 0` or `0^(-1)`. */
    DivisionByZero,
    /** An argument outside the function's domain, such as `ln(-1)`, `sqrt(-1)`, or `asin(2)`. */
    Domain,
    /** An argument or result beyond what the engine represents, such as `exp(1e12)`. */
    Overflow,
    /** A numeric value was requested from an expression containing an unknown symbol. */
    NotNumeric,
    /** An expression with no value, such as `tan(pi/2)`, `ln(0)`, or `0^0`. */
    NoValue,
    /** A calculation this version cannot perform. */
    Unsupported,
    /** A limit whose sides disagree or oscillate, or a divergent integral or series. */
    Undefined,
    /** Matrix dimensions do not match the operation. */
    DimensionMismatch,
    /** A singular matrix with zero determinant. */
    Singular,
    /** Fewer data values than a statistic requires. */
    InsufficientData,
    /** Data in which every value occurs equally often, yielding no mode. */
    NoMode,
    /** Data with zero spread where the statistic divides by it. */
    DegenerateData,
}

/**
 * Typed exception carrying a [MathError].
 */
class MathException(
    val error: MathError,
    message: String = error.name,
) : Exception(message)
