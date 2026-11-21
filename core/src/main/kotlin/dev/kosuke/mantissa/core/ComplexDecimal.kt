package dev.kosuke.mantissa.core

/**
 * Complex number represented as two arbitrary-precision [BigDecimal] components.
 */
data class ComplexDecimal(
    val real: BigDecimal,
    val imaginary: BigDecimal = BigDecimal(0),
) {
    val isReal: Boolean get() = imaginary.isZero
    val isZero: Boolean get() = real.isZero && imaginary.isZero
    val magnitudeSquared: BigDecimal get() = real * real + imaginary * imaginary

    fun roundedToSignificantDigits(digits: Int): ComplexDecimal = ComplexDecimal(
        real = real.roundedToSignificantDigits(digits),
        imaginary = imaginary.roundedToSignificantDigits(digits),
    )

    operator fun unaryMinus(): ComplexDecimal = ComplexDecimal(real = -real, imaginary = -imaginary)

    fun adding(other: ComplexDecimal, precision: Int): ComplexDecimal = ComplexDecimal(
        real = real.adding(other.real, precision),
        imaginary = imaginary.adding(other.imaginary, precision),
    )

    fun multipliedBy(other: ComplexDecimal, precision: Int): ComplexDecimal = ComplexDecimal(
        real = (real * other.real - imaginary * other.imaginary).roundedToSignificantDigits(precision),
        imaginary = (real * other.imaginary + imaginary * other.real).roundedToSignificantDigits(precision),
    )

    fun multipliedBy(factor: BigDecimal, precision: Int): ComplexDecimal = ComplexDecimal(
        real = (real * factor).roundedToSignificantDigits(precision),
        imaginary = (imaginary * factor).roundedToSignificantDigits(precision),
    )

    fun dividedBy(other: ComplexDecimal, precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val norm = other.real * other.real + other.imaginary * other.imaginary
        if (norm.isZero) throw MathException(MathError.DivisionByZero)
        val topReal = real * other.real + imaginary * other.imaginary
        val topImag = imaginary * other.real - real * other.imaginary
        return ComplexDecimal(
            real = topReal.dividedBy(norm, precision),
            imaginary = topImag.dividedBy(norm, precision),
        )
    }

    fun magnitude(precision: Int): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (isReal) return real.magnitude
        if (real.isZero) return imaginary.magnitude
        return magnitudeSquared.squareRoot(precision)
    }

    fun argument(precision: Int): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (isZero) throw MathException(MathError.Domain)
        val working = precision + 5
        if (real.isZero) {
            val quarter = BigDecimal.pi(working).dividedBy(BigDecimal(2), working)
            return (if (imaginary.isNegative) -quarter else quarter).roundedToSignificantDigits(precision)
        }
        val slope = imaginary.dividedBy(real, working)
        val base = slope.arctangent(working)
        if (!real.isNegative) return base.roundedToSignificantDigits(precision)
        val pi = BigDecimal.pi(working)
        return (if (imaginary.isNegative) base - pi else base + pi).roundedToSignificantDigits(precision)
    }

    fun power(exponent: Int, precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (exponent < 0) {
            val positive = powerPositive(-exponent.toLong(), precision + 5)
            return ComplexDecimal(BigDecimal(1)).dividedBy(positive, precision)
        }
        return powerPositive(exponent.toLong(), precision)
    }

    private fun powerPositive(exponent: Long, precision: Int): ComplexDecimal {
        val working = precision + 5
        var result = ComplexDecimal(BigDecimal(1))
        var square = this
        var remaining = exponent
        while (remaining > 0L) {
            if ((remaining and 1L) == 1L) {
                result = result.multipliedBy(square, working)
            }
            remaining = remaining shr 1
            if (remaining > 0L) {
                square = square.multipliedBy(square, working)
            }
        }
        return result.roundedToSignificantDigits(precision)
    }

    fun exp(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val scale = real.exp(precision + 5)
        if (imaginary.isZero) return ComplexDecimal(scale.roundedToSignificantDigits(precision))
        val cosine = imaginary.cos(precision + 5)
        val sine = imaginary.sin(precision + 5)
        return ComplexDecimal(scale * cosine, scale * sine).roundedToSignificantDigits(precision)
    }

    fun ln(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (isZero) throw MathException(MathError.Domain)
        val working = precision + 5
        val squared = if (isReal) real * real else magnitudeSquared
        val half = squared.ln(working).dividedBy(BigDecimal(2), working)
        val angle = if (isReal && !real.isNegative) BigDecimal(0) else argument(working)
        return ComplexDecimal(half, angle).roundedToSignificantDigits(precision)
    }

    fun sin(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val w = precision + 5
        return ComplexDecimal(
            real = real.sin(w) * imaginary.cosh(w),
            imaginary = real.cos(w) * imaginary.sinh(w),
        ).roundedToSignificantDigits(precision)
    }

    fun cos(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val w = precision + 5
        return ComplexDecimal(
            real = real.cos(w) * imaginary.cosh(w),
            imaginary = -(real.sin(w) * imaginary.sinh(w)),
        ).roundedToSignificantDigits(precision)
    }

    fun sinh(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val w = precision + 5
        return ComplexDecimal(
            real = real.sinh(w) * imaginary.cos(w),
            imaginary = real.cosh(w) * imaginary.sin(w),
        ).roundedToSignificantDigits(precision)
    }

    fun cosh(precision: Int): ComplexDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val w = precision + 5
        return ComplexDecimal(
            real = real.cosh(w) * imaginary.cos(w),
            imaginary = real.sinh(w) * imaginary.sin(w),
        ).roundedToSignificantDigits(precision)
    }

    override fun toString(): String =
        if (imaginary.isNegative) "$real - ${imaginary.magnitude}i" else "$real + ${imaginary}i"
}
