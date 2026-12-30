package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.impact.ChangeImpactConfig
import no.f12.codenavigator.navigation.impact.ChangeImpactFormatter
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** impact counts each changed method's effects and points at cnavEffects for their order. */
class ImpactEffectsTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.sql.Connection
        class Orders(private val conn: Connection) {
            fun approve() { conn.prepareStatement("update").executeUpdate(); conn.commit() }
            fun label() = "x"
        }
        class Api(private val orders: Orders) { fun post() { orders.approve(); orders.label() } }
    """.trimIndent()

    private fun impact(pattern: String) = KotlinSnippet.compile(dir, mapOf("A.kt" to source)).let { classes ->
        ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("pattern" to pattern)), listOf(classes to SourceSet.MAIN), File(dir, "cache"), ProjectConfig.load(dir), dir).impact!!
    }

    @Test
    fun `changed methods with effects get a count and a pointer to their order`() {
        val impact = impact("Orders.approve,Orders.label")

        val text = ChangeImpactFormatter.format(impact, OutputFormat.TEXT)
        assertTrue("Effects (" in text && "p.Orders.approve: 1 DB write, 1 DB commit" in text, text)
        assertEquals("p.Orders.approve: 1 DB write, 1 DB commit", ChangeImpactFormatter.format(impact, OutputFormat.TEXT, only = "effects"))
    }

    @Test
    fun `with scope prod, changed test methods are left out`() {
        val main = KotlinSnippet.compile(File(dir, "main"), mapOf("A.kt" to source))
        val test = KotlinSnippet.compile(File(dir, "test"), mapOf("T.kt" to "package p\nclass OrdersTest { fun seed(c: java.sql.Connection) { c.commit() } }\n"), classpath = listOf(main))
        val impact = ChangeImpactOrchestrator.run(
            ChangeImpactConfig.parse(mapOf("pattern" to "Orders.approve,OrdersTest.seed", "scope" to "prod")),
            listOf(main to SourceSet.MAIN, test to SourceSet.TEST), File(dir, "cache"), ProjectConfig.load(dir), dir,
        ).impact!!

        assertEquals("p.Orders.approve: 1 DB write, 1 DB commit", ChangeImpactFormatter.format(impact, OutputFormat.TEXT, only = "effects"))
    }

    @Test
    fun `a changed lambda counts towards the function it is written in`() {
        val src = "package p\nclass Jobs(private val c: java.sql.Connection) {\n    fun all() { c.commit(); Thread(object : Runnable { override fun run() { c.rollback() } }).start() }\n}\n"
        val classes = KotlinSnippet.compile(File(dir, "lambda"), mapOf("L.kt" to src))
        val changed = listOf("Jobs.all", "Jobs\$all\$1.run").joinToString(",")
        val impact = ChangeImpactOrchestrator.run(ChangeImpactConfig.parse(mapOf("pattern" to changed)), listOf(classes to SourceSet.MAIN), File(dir, "cache2"), ProjectConfig.load(dir), dir).impact!!

        assertEquals(listOf("p.Jobs.all"), ChangeImpactFormatter.format(impact, OutputFormat.TEXT, only = "effects").lines().map { it.substringBefore(':') })
    }
}
