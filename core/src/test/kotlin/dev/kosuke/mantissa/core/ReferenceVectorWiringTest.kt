package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReferenceVectorWiringTest {
    @Test
    fun allReferenceVectorJsonFilesAreWiredAndReadable() {
        val integerRoot = TestResources.loadJsonObject("integer-vectors.json")
        assertEquals(1241, integerRoot.requireArray("integers").size)
        assertEquals(40, integerRoot.requireArray("powers").size)

        val rationalRoot = TestResources.loadJsonObject("rational-vectors.json")
        assertEquals(300, rationalRoot.requireArray("fractions").size)
        assertEquals(17, rationalRoot.requireArray("decimals").size)
        assertEquals(14, rationalRoot.requireArray("invalidDecimals").size)

        val decimalRoot = TestResources.loadJsonObject("decimal-vectors.json")
        assertEquals(472, decimalRoot.requireArray("functions").size)
        assertEquals(250, decimalRoot.requireArray("arithmetic").size)
        assertEquals(120, decimalRoot.requireArray("rounding").size)
        assertEquals(60, decimalRoot.requireArray("roots").size)
        assertEquals(60, decimalRoot.requireArray("powers").size)

        val statsRoot = TestResources.loadJsonObject("statistics-vectors.json")
        assertTrue(statsRoot.fields.isNotEmpty())
    }

    @Test
    fun coreModuleExposesPureJvmEntryPoint() {
        assertEquals("Mantissa", MantissaCore.ENGINE_NAME)
    }
}
