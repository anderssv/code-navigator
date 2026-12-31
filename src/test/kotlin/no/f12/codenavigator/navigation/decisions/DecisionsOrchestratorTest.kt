package no.f12.codenavigator.navigation.decisions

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
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** cnavDecisions end to end in core: rings detected from the classes, entry points, output. */
class DecisionsOrchestratorTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.sql.Connection
        interface Orders { fun save(amount: Int) }
        class JdbcOrders(private val conn: Connection) : Orders {
            override fun save(amount: Int) { conn.prepareStatement("insert").executeUpdate() }
        }
        class OrderService(private val orders: Orders) {
            fun approve(amount: Int) { orders.save(amount) }
            fun review(amount: Int) { orders.save(-amount) }
        }
        class OrderPage(private val service: OrderService, private val conn: Connection) {
            fun submit(amount: Int) {
                if (amount > 100_000) return service.review(amount)
                service.approve(amount)
            }
            fun quiet() = conn.isClosed
        }
    """.trimIndent()

    private fun output(vararg options: Pair<String, String>, code: String = source): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to code))
        return run(listOf(classes to SourceSet.MAIN), dir, listOf(File(dir, "src")), *options)
    }

    private fun run(dirs: List<Pair<File, SourceSet>>, projectDir: File, sources: List<File>, vararg options: Pair<String, String>): String {
        val config = DecisionsConfig.parse(options.toMap())
        val output = DecisionsOrchestrator.run(config, dirs, File(dir, "cache"), projectDir, ProjectConfig.load(projectDir), BranchScan(sources, BranchScanner::scan))
        return DecisionsFormatter.output(output, config.format)
    }

    @Test
    fun `the tree of an entry point with rings detected from the classes`() {
        assertEquals(
            """
            p.OrderPage.submit  [ring 1, outermost]  A.kt:13
              if (amount > 100_000)  :13  ← leaked decision?
                IN    OrderService.review  [ring 0]  :13
                  PORT  Orders.save → JdbcOrders  :9
                return service.review(amount)  :13
              otherwise
                IN    OrderService.approve  [ring 0]  :14
                  PORT  Orders.save → JdbcOrders  :8

            Candidates to look at (outermost ring only):
              leaked decision?  A.kt:13  if (amount > 100_000)  (works something out, then calls IN)
            ${DecisionsFormatter.LEGEND}
            """.trimIndent(),
            output("pattern" to "OrderPage.submit"),
        )
    }

    @Test
    fun `a method with nothing to show says so`() =
        assertEquals("p.OrderPage.quiet  [ring 1, outermost]  A.kt:16\n  No branches or ring crossings.", output("pattern" to "OrderPage.quiet"))

    @Test
    fun `a class shows the methods with something in them and counts the rest`() {
        val text = output("pattern" to "OrderPage")

        assertTrue(text.startsWith("p.OrderPage.submit  ["), text)
        assertTrue("1 entry point without branches or ring crossings left out." in text, text)
        assertTrue("quiet" !in text, text)
    }

    @Test
    fun `without a ring boundary the branches are shown and the missing marks explained`() {
        val text = output("pattern" to "Plain.run", code = "package p\nclass Plain { fun run(a: Int) { if (a > 1) println(a) } }")

        assertTrue("if (a > 1)" in text, text)
        assertTrue(DecisionsFormatter.NO_RINGS in text, text)
    }

    @Test
    fun `without a ring boundary branches in called methods are shown too`() {
        val text = output("pattern" to "Plain.run", code = "package p\nclass Other { fun go(a: Int) { if (a > 1) println(a) } }\nclass Plain(val o: Other) { fun run(a: Int) { o.go(a) } }")

        assertTrue("  Other.go  :3\n    if (a > 1)" in text, text)
    }

    @Test
    fun `JSON carries direction, ring, arms and exits`() {
        val entry = (parseJsonObject(output("pattern" to "OrderPage.submit", "format" to "json"))["entryPoints"] as List<*>).single() as Map<*, *>
        val (choice, otherwise) = (entry["tree"] as List<*>).map { it as Map<*, *> }

        assertEquals("p.OrderPage.submit", entry["method"])
        assertEquals("choice" to "if (amount > 100_000)", choice["type"] to choice["label"])
        assertEquals("LEAKED_DECISION" to "WORKS_OUT", choice["candidate"] to choice["condition"])
        val (call, exit) = (choice["children"] as List<*>).map { it as Map<*, *> }
        assertEquals("IN" to "p.OrderService.review", call["direction"] to call["call"])
        assertEquals("exit", exit["type"])
        assertEquals("otherwise", otherwise["type"])
    }

    private fun routes(pattern: String): String {
        val root = File("test-project")
        return run(listOf(File(root, "build/classes/kotlin/main") to SourceSet.MAIN), root, listOf(File(root, "src/main/kotlin")), "pattern" to pattern)
    }

    private fun headers(text: String) = text.lines().filter { it.isNotEmpty() && !it.startsWith(" ") && "OrderDecisionRoutesKt" in it }.map { it.substringBefore("  ") }

    private val endpoints = listOf("POST /decisions/{id}/submit", "POST /decisions/{id}/cancel")

    @Test
    fun `a function or class that registers routes leads to each endpoint once`() {
        val viaCaller = routes("OrderDecisionRoutesKt.registerAll")
        val viaClass = routes("OrderDecisionRoutesKt")

        assertEquals(endpoints, headers(viaCaller), viaCaller)
        assertEquals(endpoints, headers(viaClass), viaClass)
    }

    @Test
    fun `route functions are split into their endpoints`() {
        val text = routes("OrderDecisionRoutesKt.registerDecisionRoutes")

        assertEquals(endpoints, headers(text), text)
        val submit = text.substringAfter("/submit").substringBefore("/cancel")
        assertTrue("if (amount > 100_000)" in submit && "otherwise" in submit, text)
        assertTrue("if (reason == null)" !in submit, text)
        assertTrue("if (reason == null)" in text.substringAfter("/cancel"), text)
    }

    @Test
    fun `a target is required`() {
        assertFailsWith<IllegalArgumentException> { DecisionsConfig.parse(emptyMap()) }
        assertFailsWith<IllegalArgumentException> { DecisionsConfig.parse(mapOf("pattern" to "A.b", "maxdepth" to "0")) }
    }

    @Test
    fun `only candidates prints just the list, or that there are none`() {
        assertEquals(
            "leaked decision?  A.kt:13  if (amount > 100_000)  (works something out, then calls IN)",
            output("pattern" to "OrderPage", "only" to "candidates"),
        )
        assertEquals("No candidates.", output("pattern" to "OrderPage.quiet", "only" to "candidates"))
        assertFailsWith<IllegalArgumentException> { DecisionsConfig.parse(mapOf("pattern" to "A.b", "only" to "trees")) }
    }

    @Test
    fun `only candidates without rings says why there are none`() =
        assertEquals(DecisionsFormatter.NO_RINGS, output("pattern" to "Plain.run", "only" to "candidates", code = "package p\nclass Plain { fun run(a: Int) { if (a > 1) println(a) } }"))

    private val sandwiches = """
        package p
        import java.sql.Connection
        interface Orders { fun save(amount: Int) }
        class JdbcOrders(private val conn: Connection) : Orders { override fun save(amount: Int) { conn.commit() } }
        class OrderService(private val orders: Orders) {
            fun known(id: Int): Boolean { orders.save(id); return true }
            fun approve(amount: Int) { orders.save(amount) }
        }
        class OrderPage(private val service: OrderService, private val conn: Connection) {
            fun one(id: Int) { if (service.known(id)) service.approve(id) }
            fun two(id: Int) { if (!service.known(id)) service.approve(id) }
            fun close() = conn.close()
        }
    """.trimIndent()

    @Test
    fun `sandwiches are counted in the list, marked in the tree and complete in JSON`() {
        val count = "2 sandwiches (calls IN, branches on an answer, calls IN again): a weak sign, marked in the trees and listed in JSON."

        assertEquals(count, output("pattern" to "OrderPage", "only" to "candidates", code = sandwiches))
        val text = output("pattern" to "OrderPage", code = sandwiches)
        assertTrue("if (service.known(id))  :10  ← sandwich?" in text && "Candidates to look at (outermost ring only):\n  $count" in text, text)
        assertEquals(2, Regex("\"candidate\":\"SANDWICH\"").findAll(output("pattern" to "OrderPage", "only" to "candidates", "format" to "json", code = sandwiches)).count())
    }

    @Test
    fun `scope decides whose methods are entry points, production unless asked`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        fun found(set: SourceSet, vararg options: Pair<String, String>) =
            "p.OrderPage.submit" in run(listOf(classes to set), dir, listOf(File(dir, "src")), "pattern" to "OrderPage.submit", *options)

        assertTrue(found(SourceSet.MAIN))
        assertEquals(false, found(SourceSet.TEST))
        assertTrue(found(SourceSet.TEST, "scope" to "test"))
        assertTrue(found(SourceSet.TEST, "scope" to "all"))
        assertEquals(false, found(SourceSet.MAIN, "scope" to "test"))
    }
}
