package no.f12.codenavigator.analysis

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

/** Norwegian and other comma-decimal locales: the JSON number must still be a JSON number, and nothing may throw. */
class VolatilityLocaleTest {

    @Test
    fun `volatility json is valid in a comma-decimal locale`() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("nb-NO"))
        try {
            val json = PackageVolatilityFormatter.formatJson(PackageVolatilityResult(listOf(PackageVolatility("a.b", revisions = 5, totalChurn = 9, fileCount = 2, avgRevisionsPerFile = 2.5))))

            assertTrue(json.contains("\"avgRevisionsPerFile\":2.5"), json)
        } finally {
            Locale.setDefault(previous)
        }
    }
}

class DecimalsAreLocaleIndependentTest {
    @Test
    fun `no number is formatted with the system locale`() {
        val systemLocale = Regex(""""[^"\n]*%[0-9.]*f[^"\n]*"\.format\((?!java\.util\.Locale\.ROOT)|String\.format\((?!java\.util\.Locale\.ROOT)""")
        val offenders = listOf("src/core", "src/gradle", "src/maven").flatMap { root ->
            java.io.File(root).walkTopDown().filter { it.isFile && it.extension == "kt" }
                .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (systemLocale.containsMatchIn(l)) "${f.path}:${i + 1}" else null } }.toList()
        }
        kotlin.test.assertEquals(emptyList(), offenders)
    }
}
