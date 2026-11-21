package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.max

class SpecialFunctionsTests {
    private fun loadSpecial(): JsonValue.Obj =
        TestResources.loadJsonObject("statistics-vectors.json").requireObj("special")

    @Test
    fun erfAndErfcMatchOracle() {
        for (raw in loadSpecial().requireArray("erf")) {
            val item = raw as JsonValue.Obj
            val x = parseDecimalOrFraction(item.requireString("x"), precision = 80)
            val erf = x.erf(50)
            val erfc = x.erfc(50)
            val wantErf = requireDecimal(item.requireString("erf"))
            val wantErfc = requireDecimal(item.requireString("erfc"))
            assertTrue(decimalsAgree(erf, wantErf), "erf(${item.requireString("x")}) = $erf, expected $wantErf")
            assertTrue(decimalsAgree(erfc, wantErfc), "erfc(${item.requireString("x")}) = $erfc, expected $wantErfc")
        }
        assertEquals(BigDecimal(0), BigDecimal(0).erf())
        assertEquals(BigDecimal(1), BigDecimal(0).erfc())
    }

    @Test
    fun probitMatchesOracle() {
        for (raw in loadSpecial().requireArray("probit")) {
            val item = raw as JsonValue.Obj
            val p = requireDecimal(item.requireString("p"))
            val z = p.probit(50)
            val want = requireDecimal(item.requireString("z"))
            assertTrue(decimalsAgree(z, want), "probit(${item.requireString("p")}) = $z, expected $want")
        }
        assertEquals(BigDecimal(0), requireDecimal("0.5").probit())
        assertMathError(MathError.Domain) { BigDecimal(0).probit() }
        assertMathError(MathError.Domain) { BigDecimal(1).probit() }
        assertMathError(MathError.Domain) { requireDecimal("1.5").probit() }
    }

    @Test
    fun gammaAndLogGammaMatchOracle() {
        for (raw in loadSpecial().requireArray("gamma")) {
            val item = raw as JsonValue.Obj
            val x = requireDecimal(item.requireString("x"))
            val gotGamma = x.gamma(50)
            val wantGamma = requireDecimal(item.requireString("gamma"))
            assertTrue(decimalsAgree(gotGamma, wantGamma), "gamma(${item.requireString("x")}) = $gotGamma")

            val gotLgamma = x.lgamma(50)
            val wantLgamma = requireDecimal(item.requireString("lgamma"))
            if (wantLgamma.magnitude < BigDecimal(BigInt.ONE, -100)) {
                assertTrue(gotLgamma.magnitude < BigDecimal(BigInt.ONE, -45), "lgamma(${item.requireString("x")})")
            } else {
                assertTrue(decimalsAgree(gotLgamma, wantLgamma), "lgamma(${item.requireString("x")}) = $gotLgamma")
            }
        }
        val neg = requireDecimal("-1.5").gamma(50)
        val expected = (BigDecimal.pi(60).squareRoot(60) * BigDecimal(4)).dividedBy(BigDecimal(3), 60)
        assertTrue(decimalsAgree(neg, expected), "gamma(-1.5) = $neg")
        assertMathError(MathError.Domain) { BigDecimal(-2).gamma(20) }
        assertMathError(MathError.Domain) { BigDecimal(0).gamma(20) }
    }

    @Test
    fun incompleteGammaMatchesOracle() {
        for (raw in loadSpecial().requireArray("gammainc")) {
            val item = raw as JsonValue.Obj
            val a = requireDecimal(item.requireString("a"))
            val x = requireDecimal(item.requireString("x"))
            val p = BigDecimal.gammaP(a, x, 50)
            val q = BigDecimal.gammaQ(a, x, 50)
            val wantP = requireDecimal(item.requireString("p"))
            val wantQ = requireDecimal(item.requireString("q"))
            assertTrue(decimalsAgree(p, wantP), "P($a, $x) = $p, expected $wantP")
            assertTrue(decimalsAgree(q, wantQ), "Q($a, $x) = $q, expected $wantQ")
        }
    }

    @Test
    fun incompleteBetaMatchesOracle() {
        for (raw in loadSpecial().requireArray("betainc")) {
            val item = raw as JsonValue.Obj
            val x = requireDecimal(item.requireString("x"))
            val a = requireDecimal(item.requireString("a"))
            val b = requireDecimal(item.requireString("b"))
            val lower = BigDecimal.betaI(x, a, b, 50)
            val upper = BigDecimal.betaIComplement(x, a, b, 50)
            val wantLower = requireDecimal(item.requireString("lower"))
            val wantUpper = requireDecimal(item.requireString("upper"))
            assertTrue(decimalsAgree(lower, wantLower), "I_$x($a, $b) = $lower, expected $wantLower")
            assertTrue(decimalsAgree(upper, wantUpper), "1-I_$x($a, $b) = $upper, expected $wantUpper")
        }
    }

    @Test
    fun incompleteInversesMatchOracle() {
        for (raw in loadSpecial().requireArray("gammaInverse")) {
            val item = raw as JsonValue.Obj
            val a = requireDecimal(item.requireString("a"))
            val p = requireDecimal(item.requireString("p"))
            val got = BigDecimal.inverseGammaP(a, p, 50)
            val want = requireDecimal(item.requireString("x"))
            assertTrue(decimalsAgree(got, want), "inverseGammaP($a, $p) = $got, expected $want")
        }
        for (raw in loadSpecial().requireArray("betaInverse")) {
            val item = raw as JsonValue.Obj
            val p = requireDecimal(item.requireString("p"))
            val a = requireDecimal(item.requireString("a"))
            val b = requireDecimal(item.requireString("b"))
            val got = BigDecimal.inverseBetaI(p, a, b, 50)
            val want = requireDecimal(item.requireString("x"))
            assertTrue(decimalsAgree(got, want), "inverseBetaI($p, $a, $b) = $got, expected $want")
        }
    }

    @Test
    fun machineDoubleSpecialFunctionsAgreeTo11Digits() {
        val special = loadSpecial()
        for (raw in special.requireArray("gammainc")) {
            val item = raw as JsonValue.Obj
            val (p, q) = SpecialDouble.gamma(
                requireDecimal(item.requireString("a")).doubleValue,
                requireDecimal(item.requireString("x")).doubleValue,
            )
            val wantP = requireDecimal(item.requireString("p")).doubleValue
            val wantQ = requireDecimal(item.requireString("q")).doubleValue
            assertTrue(abs(p - wantP) <= 1e-11 * max(wantP, 1e-300), "SpecialDouble.gamma P: $p vs $wantP")
            assertTrue(abs(q - wantQ) <= 1e-11 * max(wantQ, 1e-300), "SpecialDouble.gamma Q: $q vs $wantQ")
        }
        for (raw in special.requireArray("betainc")) {
            val item = raw as JsonValue.Obj
            val x = requireDecimal(item.requireString("x")).doubleValue
            val a = requireDecimal(item.requireString("a")).doubleValue
            val b = requireDecimal(item.requireString("b")).doubleValue
            val (lo, hi) = SpecialDouble.beta(x, 1.0 - x, a, b)
            val wantLo = requireDecimal(item.requireString("lower")).doubleValue
            val wantHi = requireDecimal(item.requireString("upper")).doubleValue
            assertTrue(abs(lo - wantLo) <= 1e-11 * max(wantLo, 1e-300), "SpecialDouble.beta lower: $lo vs $wantLo")
            assertTrue(abs(hi - wantHi) <= 1e-11 * max(wantHi, 1e-300), "SpecialDouble.beta upper: $hi vs $wantHi")
        }
        for (p in listOf(0.001, 0.1, 0.5, 0.9, 0.999)) {
            val zDouble = NormalDouble.quantile(p)
            val zDec = requireDecimal(p.toString()).probit(20).doubleValue
            assertTrue(abs(zDouble - zDec) <= 1e-9 * max(1.0, abs(zDec)), "NormalDouble.quantile($p): $zDouble vs $zDec")
        }
    }

    @Test
    fun adversarialEdgeCasesForErfAndSpecialDouble() {
        // Tiny erf inputs must not trigger exponent alignment crash or 32-bit exponent overflow.
        for (tinyText in listOf("1e-200000000", "1e-1000000000")) {
            val tiny = requireDecimal(tinyText)
            val expected = (BigDecimal(2).dividedBy(BigDecimal.pi(70).squareRoot(70), 70) * tiny)
                .roundedToSignificantDigits(50)
            assertEquals(expected, tiny.erf(50), "erf($tinyText)")
        }

        // NaN and non-finite inputs in SpecialDouble must return NaN immediately.
        val betaNan1 = SpecialDouble.beta(Double.NaN, 0.0, 1.0, 1.0)
        assertTrue(betaNan1.first.isNaN() && betaNan1.second.isNaN())
        val betaNan2 = SpecialDouble.beta(0.0, Double.NaN, 1.0, 1.0)
        assertTrue(betaNan2.first.isNaN() && betaNan2.second.isNaN())
        val betaNan3 = SpecialDouble.beta(0.0, 1.0, Double.NaN, 1.0)
        assertTrue(betaNan3.first.isNaN() && betaNan3.second.isNaN())
        assertTrue(SpecialDouble.inverseGamma(2.0, Double.NaN).isNaN())
        assertTrue(SpecialDouble.inverseGamma(Double.POSITIVE_INFINITY, 0.5).isNaN())
        assertTrue(SpecialDouble.inverseBeta(Double.NaN, 2.0, 2.0).isNaN())
        assertTrue(SpecialDouble.inverseBeta(0.5, Double.NaN, 2.0).isNaN())
        assertTrue(SpecialDouble.inverseBeta(0.5, 2.0, Double.NaN).isNaN())
    }
}
