package dev.kosuke.mantissa

import dev.kosuke.mantissa.accessibility.SpeechResources
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * JVM test implementation of [SpeechResources] backed by the real Android XML string resources
 * (`values/strings.xml` and `values-ja/strings.xml`), ensuring TalkBack speech tests verify the
 * actual shipped resource strings in both languages.
 */
class XmlSpeechResources(private val locale: Locale) : SpeechResources {
    private val stringsById: Map<Int, String> = load(locale)

    override fun get(id: Int, vararg args: Any): String {
        val template = stringsById[id]
            ?: error("Missing string resource for id=$id in locale=${locale.language}")
        return if (args.isEmpty()) template else String.format(locale, template, *args)
    }

    companion object {
        private val idToName: Map<Int, String> by lazy {
            R.string::class.java.fields.associate { field ->
                field.getInt(null) to field.name
            }
        }

        private fun findAppModuleDir(): File {
            val candidates = listOf(File("."), File("app"))
            return candidates.first { File(it, "src/main/res/values/strings.xml").exists() }
        }

        private fun load(locale: Locale): Map<Int, String> {
            val appDir = findAppModuleDir()
            val relative = if (locale.language == Locale.JAPANESE.language) {
                "src/main/res/values-ja/strings.xml"
            } else {
                "src/main/res/values/strings.xml"
            }
            val file = File(appDir, relative)
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val byName = HashMap<String, String>(nodes.length)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                val name = el.attributes.getNamedItem("name").nodeValue
                byName[name] = unescapeAndroidXml(el.textContent)
            }
            val result = HashMap<Int, String>(byName.size)
            for ((id, name) in idToName) {
                byName[name]?.let { result[id] = it }
            }
            return result
        }

        private fun unescapeAndroidXml(raw: String): String {
            val trimmed = if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
                raw.substring(1, raw.length - 1)
            } else {
                raw
            }
            val sb = StringBuilder(trimmed.length)
            var i = 0
            while (i < trimmed.length) {
                val ch = trimmed[i]
                if (ch == '\\' && i + 1 < trimmed.length) {
                    when (val next = trimmed[i + 1]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        '\'', '"', '\\' -> sb.append(next)
                        else -> sb.append(next)
                    }
                    i += 2
                } else {
                    sb.append(ch)
                    i++
                }
            }
            return sb.toString()
        }
    }
}
