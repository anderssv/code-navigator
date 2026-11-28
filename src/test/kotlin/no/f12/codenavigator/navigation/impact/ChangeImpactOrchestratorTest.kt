package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChangeImpactOrchestratorTest {

    @TempDir
    lateinit var cache: File

    private val dirs = listOf(
        File("test-project/build/classes/kotlin/main") to SourceSet.MAIN,
        File("test-project/build/classes/kotlin/test") to SourceSet.TEST,
    )
    private val pkg = "com.example.variants.position"

    private fun run(vararg props: Pair<String, String>) =
        ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf(*props)), dirs, cache)

    @Test
    fun `a method's change impact reaches through callers to the entry point and the tests`() {
        val output = run("pattern" to "Person.actionsOn")

        val impacted = output.impact!!.impacted.associate { it.method.qualifiedName to it.distance }
        assertEquals(1, impacted["$pkg.PersonUser.use"])
        assertEquals(2, impacted["$pkg.PersonPage.section"])
        assertEquals(3, impacted["$pkg.PersonRoutes.get"])
        assertTrue(output.impact.entryPoints.any { it.method.qualifiedName == "$pkg.PersonRoutes.get" })
        assertTrue(output.impact.testClasses.any { it.toString() == "$pkg.PersonUserTest" })
    }

    @Test
    fun `a class's change impact includes classes that only hold it as a type`() {
        val output = run("pattern" to "$pkg.Person")

        assertTrue(output.impact!!.impacted.any { it.method.className.toString() == "$pkg.PersonHolder" }, "${output.impact.impacted}")
        assertTrue(output.impact.impacted.any { it.method.qualifiedName == "$pkg.PersonRoutes.get" })
    }

    @Test
    fun `a source position works as the target`() {
        val output = run("file" to "src/main/kotlin/com/example/variants/position/Person.kt", "line" to "6")

        assertEquals(setOf("$pkg.Person.actionsOn"), output.impact!!.changed.map { it.qualifiedName }.toSet())
    }

    @Test
    fun `llm output leads with a summary, then entry points, tests and the impacted methods by package`() {
        val output = run("pattern" to "Person.actionsOn", "format" to "llm")

        val text = ChangeImpactFormatter.format(output.impact!!, OutputFormat.LLM)
        val lines = text.lines()
        assertTrue(Regex("""^Change impact of $pkg\.Person\.actionsOn: \d+ impacted methods? in \d+ files? \(prod \d+, test 1\), \d+ entry points?, 1 test class""").containsMatchIn(lines[0]), lines[0])
        assertTrue(text.contains("Entry points:") && text.contains("Tests to run:") && text.contains("Impacted, by package:"), text)
    }

    @Test
    fun `an unknown target says so`() {
        assertEquals(null, run("pattern" to "Nope.nothing").impact)
    }

    @Test
    fun `a top-level function by its bare name, and an inline one at that, reaches its callers`() {
        val output = run("pattern" to "withPoll")

        assertTrue(output.impact!!.impacted.any { it.method.qualifiedName == "com.example.variants.inlinecallers.AdminRoutes.handleEdit" }, "${output.impact.impacted}")
    }
}
