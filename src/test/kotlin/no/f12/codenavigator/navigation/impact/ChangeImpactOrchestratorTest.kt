package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.ProjectConfig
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
        ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf(*props)), dirs, cache, ProjectConfig.EMPTY, File("test-project"))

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

    @Test
    fun `several patterns give one combined impact`() {
        val output = run("pattern" to "Person.actionsOn,Person.greet")

        assertEquals(setOf("$pkg.Person.actionsOn", "$pkg.Person.greet"), output.impact!!.changed.map { it.qualifiedName }.toSet())
        assertTrue(output.impact.impacted.any { it.method.qualifiedName == "$pkg.PersonRoutes.get" })
    }

    @Test
    fun `changed-since takes the changed methods from the git diff, uncommitted changes included`() {
        val repo = File(cache, "repo").apply { mkdirs() }
        val rel = "src/main/kotlin/com/example/variants/position/Person.kt"
        val file = File(repo, rel).apply { parentFile.mkdirs() }
        File("test-project/$rel").copyTo(file)
        fun git(vararg args: String) = check(ProcessBuilder(listOf("git", "-c", "user.email=t@t", "-c", "user.name=t", "-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null") + args).directory(repo).start().waitFor() == 0) { args.toList() }
        git("init", "-q", "-b", "main"); git("add", "."); git("commit", "-qm", "base")
        file.writeText(file.readLines().mapIndexed { i, l -> if (i == 5) "$l // changed" else l }.joinToString("\n") + "\n")

        val output = ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("changed-since" to "main")), dirs, cache, ProjectConfig.load(repo), repo)

        assertEquals(setOf("$pkg.Person.actionsOn"), output.impact!!.changed.map { it.qualifiedName }.toSet())
        assertTrue(output.impact.entryPoints.any { it.method.qualifiedName == "$pkg.PersonRoutes.get" })
    }

    @Test
    fun `the change impact names the Ktor endpoints it reaches, their guards, and the tests that call them over HTTP`() {
        val output = run("pattern" to "OrderService.submit", "format" to "llm")
        val impact = output.impact!!

        assertEquals(
            listOf("POST /api/v1/orders/submit, inside withOrderSubmitRole → authenticate(orders)"),
            impact.endpoints.map { it.toString() },
        )
        assertEquals(setOf("com.example.variants.ktorroutes.OrderHarness", "com.example.variants.ktorroutes.OrderHarnessUse", "com.example.variants.ktorroutes.OrderRoutesTest"), impact.testClasses.map { it.toString() }.toSet())
        assertTrue(impact.impacted.none { it.method.className.toString().contains('$') }, "compiler-made bodies collapse: ${impact.impacted}")
        assertEquals(listOf("com.example.variants.ktorroutes.OrderRoutesKt.module"), impact.entryPoints.map { it.method.qualifiedName }, "a test calling it doesn't stop it being an entry point")
        val text = ChangeImpactFormatter.format(impact, OutputFormat.LLM)
        assertTrue(text.contains("Endpoints:\n  POST /api/v1/orders/submit, inside withOrderSubmitRole → authenticate(orders)"), text)
        assertTrue(text.lines().first().contains("1 endpoint"), text.lines().first())
    }

    @Test
    fun `several file positions at once, and a position outside any declaration is skipped with a note`() {
        val file = "src/main/kotlin/com/example/variants/position/Person.kt"
        val output = run("file" to "$file:6,$file:10,$file:1")

        assertEquals(setOf("$pkg.Person.actionsOn", "$pkg.Person.greet"), output.impact!!.changed.map { it.qualifiedName }.toSet())
        assertEquals(listOf("$file:1 is not inside a declaration (package, imports or between declarations); skipped"), output.notes)
    }

    @Test
    fun `only a position outside any declaration gives no impact and says why`() {
        val output = run("file" to "src/main/kotlin/com/example/variants/position/Person.kt", "line" to "1")

        assertEquals(null, output.impact)
        assertTrue(output.notes.single().contains("not inside a declaration"), "${output.notes}")
    }

    @Test
    fun `only with nothing to list says none in text and stays an empty array in json`() {
        val impact = run("pattern" to "OrderService.submit").impact!!.copy(effects = emptyMap(), endpoints = emptyList())

        assertEquals("none", ChangeImpactFormatter.format(impact, OutputFormat.TEXT, only = "effects"))
        assertEquals("none", ChangeImpactFormatter.format(impact, OutputFormat.LLM, only = "endpoints"))
        assertEquals("[]", ChangeImpactFormatter.format(impact, OutputFormat.JSON, only = "effects"))
    }

    @Test
    fun `only prints one section, one per line, for scripts`() {
        val impact = run("pattern" to "OrderService.submit").impact!!

        assertEquals(
            "POST /api/v1/orders/submit, inside withOrderSubmitRole → authenticate(orders)",
            ChangeImpactFormatter.format(impact, OutputFormat.LLM, only = "endpoints"),
        )
        assertEquals(
            listOf("OrderHarness", "OrderHarnessUse", "OrderRoutesTest").joinToString("\n") { "com.example.variants.ktorroutes.$it" },
            ChangeImpactFormatter.format(impact, OutputFormat.TEXT, only = "tests"),
        )
        assertEquals("""[{"verb":"POST","path":"/api/v1/orders/submit","guards":["withOrderSubmitRole","authenticate(orders)"]}]""", ChangeImpactFormatter.format(impact, OutputFormat.JSON, only = "endpoints"))
    }

    @Test
    fun `skipped positions are listed in the output`() {
        val file = "src/main/kotlin/com/example/variants/position/Person.kt"
        val output = run("file" to "$file:6,$file:1")

        val text = ChangeImpactFormatter.format(output.impact!!, OutputFormat.LLM, notes = output.notes)
        assertTrue(text.contains("Skipped:\n  $file:1 is not inside a declaration"), text)
    }
}
