package dev.kosuke.mantissa

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourcesParityTest {
    private fun findAppModuleDir(): File {
        val candidates = listOf(File("."), File("app"))
        return candidates.first { File(it, "src/main/res/values/strings.xml").exists() }
    }

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            result[name] = el.textContent
        }
        return result
    }

    private fun placeholders(text: String): Set<String> =
        Regex("%\\d+\\$[sd]").findAll(text).map { it.value }.toSet()

    @Test
    fun englishAndJapaneseStringsHaveExactKeyAndPlaceholderParity() {
        val appDir = findAppModuleDir()
        val en = parseStrings(File(appDir, "src/main/res/values/strings.xml"))
        val ja = parseStrings(File(appDir, "src/main/res/values-ja/strings.xml"))

        assertTrue(en.size >= 80, "Expected full localized string set, got ${en.size}")
        assertEquals(en.keys, ja.keys, "EN and JA strings.xml keys must match 100%")

        for ((key, enVal) in en) {
            val jaVal = ja.getValue(key)
            assertTrue(enVal.isNotBlank(), "EN string '$key' must not be blank")
            assertTrue(jaVal.isNotBlank(), "JA string '$key' must not be blank")
            assertEquals(
                placeholders(enVal),
                placeholders(jaVal),
                "Format placeholders mismatch for key '$key': EN='$enVal' vs JA='$jaVal'",
            )
        }
    }

    @Test
    fun manifestDeclaresNoInternetOrNetworkPermissions() {
        val appDir = findAppModuleDir()
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("android.permission.INTERNET"), "Mantissa must remain 100% offline")
        assertFalse(manifest.contains("ACCESS_NETWORK_STATE"), "Mantissa must not declare network permissions")
    }

    @Test
    fun adaptiveIconAndAllDensityMipmapsExist() {
        val appDir = findAppModuleDir()
        val resDir = File(appDir, "src/main/res")
        assertTrue(File(resDir, "drawable/ic_launcher_background.xml").exists())
        assertFalse(File(resDir, "drawable/ic_launcher_foreground.xml").exists(), "Legacy placeholder vector should be removed")

        for (name in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val xml = File(resDir, "mipmap-anydpi-v26/$name").readText()
            assertTrue(xml.contains("<background"), "$name missing background")
            assertTrue(xml.contains("<foreground"), "$name missing foreground")
            assertTrue(xml.contains("<monochrome"), "$name missing monochrome")
        }

        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        val pngs = listOf(
            "ic_launcher.png",
            "ic_launcher_round.png",
            "ic_launcher_foreground.png",
            "ic_launcher_monochrome.png",
        )
        for (density in densities) {
            for (png in pngs) {
                val file = File(resDir, "mipmap-$density/$png")
                assertTrue(file.exists() && file.length() > 100L, "Missing or empty $file")
            }
        }
    }
}
