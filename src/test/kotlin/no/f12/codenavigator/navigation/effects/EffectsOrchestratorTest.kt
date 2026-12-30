package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.formatting.parseJsonObject
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** cnavEffects end to end in core: targets, the project's own effects from cnav-config.json, branches, output. */
class EffectsOrchestratorTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.sql.Connection
        class SignatureService { fun sign(doc: String): String = doc.reversed() }
        class Orders(private val conn: Connection, private val signer: SignatureService) {
            fun approve(signed: Boolean) {
                conn.prepareStatement("update orders").executeUpdate()
                conn.commit()
                if (signed) signer.sign("doc")
            }
            fun quiet() = 42
        }
    """.trimIndent()

    private fun run(vararg options: Pair<String, String>): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        File(dir, "cnav-config.json").writeText("""{"effects":{"Signing":["*.SignatureService.sign"]}}""")
        val config = EffectsConfig.parse(options.toMap())
        val output = EffectsOrchestrator.run(config, listOf(classes to SourceSet.MAIN), File(dir, "cache"), dir, ProjectConfig.load(dir), BranchScan(listOf(File(dir, "src")), BranchScanner::scan))
        return EffectsFormatter.output(output, config.format)
    }

    @Test
    fun `a method's effects with the project's own kinds and branches`() {
        val text = run("pattern" to "Orders.approve")

        assertTrue(text.startsWith("Effects of p.Orders.approve"), text)
        val lines = text.lines().filter { it.matches(Regex("""\d+\. .*""")) }.map { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "").replace(Regex("""\s+:\d+$"""), "") }
        assertEquals(
            listOf(
                "1. DB write  PreparedStatement.executeUpdate  (Orders.approve)",
                "2. DB commit  Connection.commit  (Orders.approve)",
                "3. if (signed)",
                "4.   Signing  SignatureService.sign  (Orders.approve)",
            ),
            lines,
        )
    }

    @Test
    fun `a method without effects says what was looked for`() {
        val text = run("pattern" to "Orders.quiet")

        assertTrue("No effects found" in text && "DB write" in text && "Signing" in text, text)
    }

    @Test
    fun `json carries the structure`() {
        val json = parseJsonObject(run("pattern" to "Orders.approve", "format" to "json"))

        @Suppress("UNCHECKED_CAST")
        val methods = json["methods"] as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val effects = methods.single()["effects"] as List<Map<String, Any?>>
        assertEquals(listOf("effect", "effect", "condition"), effects.map { it["type"] })
        assertEquals("DB write", effects.first()["kind"])
    }
}
