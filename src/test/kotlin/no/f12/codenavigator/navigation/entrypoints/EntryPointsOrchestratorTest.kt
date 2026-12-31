package no.f12.codenavigator.navigation.entrypoints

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

/** cnavEntryPoints end to end in core: for each entry point, the choices before it changes something, and where it changes things. */
class EntryPointsOrchestratorTest {

    @TempDir lateinit var dir: File

    private val mapping = "package org.springframework.web.bind.annotation\nannotation class GetMapping(val v: String = \"\")\nannotation class PostMapping(val v: String = \"\")"

    private val source = """
        package p
        import java.net.URI
        import java.net.http.HttpClient
        import java.net.http.HttpRequest
        import java.net.http.HttpResponse
        import java.sql.Connection
        import org.springframework.web.bind.annotation.GetMapping
        import org.springframework.web.bind.annotation.PostMapping

        interface Orders { fun save(amount: Int); fun count(): Int }
        class JdbcOrders(private val conn: Connection) : Orders {
            override fun save(amount: Int) {
                if (conn.isReadOnly) conn.isReadOnly = false
                if (conn.isClosed) return
                conn.prepareStatement("insert").executeUpdate()
                conn.commit()
            }
            override fun count() = conn.prepareStatement("select").executeQuery().getInt(1)
        }
        interface Notifier { fun notify(amount: Int) }
        class HttpNotifier(private val http: HttpClient) : Notifier {
            override fun notify(amount: Int) { http.send(HttpRequest.newBuilder(URI("http://x/y")).build(), HttpResponse.BodyHandlers.discarding()) }
        }
        class OrderService(private val orders: Orders, private val notifier: Notifier) {
            fun approve(amount: Int) {
                if (amount < 0) throw IllegalArgumentException()
                orders.save(amount)
                if (amount > 10) notifier.notify(amount)
            }
            fun touch() = orders.save(0)
            fun count() = orders.count()
        }
        class OrderPage(private val service: OrderService, private val conn: Connection) {
            @PostMapping fun submit(amount: Int?) {
                if (amount == null) return
                if (amount > 5) println("large")
                when { amount > 7 -> service.approve(1); else -> service.approve(amount) }
            }
            @GetMapping fun view() = service.touch()
            @GetMapping fun count() = service.count()
            fun helper() = service.touch()
            fun ready() = !conn.isClosed
        }
    """.trimIndent()

    private fun output(vararg options: Pair<String, String>): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source, "M.kt" to mapping))
        return run(listOf(classes to SourceSet.MAIN), listOf(File(dir, "src")), *options)
    }

    private fun run(dirs: List<Pair<File, SourceSet>>, sources: List<File>, vararg options: Pair<String, String>): String {
        val config = EntryPointsConfig.parse(options.toMap())
        val output = EntryPointsOrchestrator.run(config, dirs, File(dir, "cache"), dir, ProjectConfig.load(dir), BranchScan(sources, BranchScanner::scan))
        return EntryPointsFormatter.output(output, config.format)
    }

    @Test
    fun `entry points with the most choices on the way in come first, with the systems they change`() = assertEquals(
        """
        3 entry points, 2 change something. Choices before a change: total (way in + core + way out).
          5 (2 + 2 + 1)  spring @PostMapping p.OrderPage.submit  A.kt:35  changes SQL, HTTP via HttpNotifier
          1 (0 + 0 + 1)  spring @GetMapping p.OrderPage.view  A.kt:39  changes SQL  ← a GET that changes something
        ${EntryPointsFormatter.LEGEND}
        """.trimIndent(),
        output(),
    )

    @Test
    fun `a pattern lists the choices, each with its place`() = assertEquals(
        """
        1 entry point, 1 changes something. Choices before a change: total (way in + core + way out).
          5 (2 + 2 + 1)  spring @PostMapping p.OrderPage.submit  A.kt:35  changes SQL, HTTP via HttpNotifier
            way in   A.kt:35  if (amount == null)
            way in   A.kt:37  when
            core     A.kt:26  if (amount < 0)
            way out  A.kt:14  if (conn.isClosed)
            core     A.kt:28  if (amount > 10)
        ${EntryPointsFormatter.LEGEND}
        """.trimIndent(),
        output("pattern" to "OrderPage.submit"),
    )

    @Test
    fun `any method can be measured as an entry point`() =
        assertTrue("1 (0 + 0 + 1)  p.OrderPage.helper  A.kt:" in output("pattern" to "OrderPage.helper"), output("pattern" to "OrderPage.helper"))

    @Test
    fun `an unknown pattern finds nothing`() = assertEquals("No entry points found.", output("pattern" to "Nope.nope"))

    @Test
    fun `JSON has the split, the choices and the systems`() {
        val json = parseJsonObject(output("pattern" to "OrderPage.submit", "format" to "json"))
        val entry = (json["entryPoints"] as List<*>).single() as Map<*, *>
        val choices = entry["choices"] as Map<*, *>

        assertEquals(listOf("5", "2", "2", "1"), listOf("total", "wayIn", "core", "wayOut").map { choices[it].toString().substringBefore('.') })
        assertEquals(listOf("SQL", "HTTP via HttpNotifier"), (entry["changes"] as List<*>).map { (it as Map<*, *>)["system"] })
        assertEquals(listOf("IN", "IN", "CORE", "OUT", "CORE"), (choices["list"] as List<*>).map { (it as Map<*, *>)["place"] })
    }

    @Test
    fun `Ktor routes are entry points of their own, also by path`() {
        val classes = File("test-project/build/classes/kotlin/main") to SourceSet.MAIN
        val sources = listOf(File("test-project/src/main/kotlin"))

        assertTrue("POST /decisions/{id}/submit" in run(listOf(classes), sources, "pattern" to "/decisions", "all" to "true"))
        assertTrue("/cancel" !in run(listOf(classes), sources, "pattern" to "POST /decisions/{id}/submit", "all" to "true"))
    }

    @Test
    fun `a word that is no class or method finds routes by name`() {
        val classes = File("test-project/build/classes/kotlin/main") to SourceSet.MAIN

        val text = run(listOf(classes), listOf(File("test-project/src/main/kotlin")), "pattern" to "decisions/")
        val word = run(listOf(classes), listOf(File("test-project/src/main/kotlin")), "pattern" to "cancel")

        assertTrue("POST /decisions/{id}/cancel" in text && "POST /decisions/{id}/cancel" in word, word)
    }

    @Test
    fun `what changes nothing is left out, unless all are asked for`() {
        assertTrue("OrderPage.count" !in output())
        assertTrue("0 (0 + 0 + 0)  spring @GetMapping p.OrderPage.count  A.kt:40  changes nothing seen" in output("all" to "true"), output("all" to "true"))
    }

    @Test
    fun `numbers past the depth limit are marked as lower bounds`() {
        val text = output("maxdepth" to "1")

        assertTrue("+ = at least" in output("maxdepth" to "1", "all" to "true"), text)
        assertTrue("+ = at least" !in output())
    }

    @Test
    fun `top limits the list and says how many are left`() {
        val text = output("top" to "1")

        assertTrue("OrderPage.submit" in text && "OrderPage.view" !in text && "1 more not shown." in text, text)
    }

    @Test
    fun `scope decides whose entry points are listed, production unless asked`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source, "M.kt" to mapping))
        fun entries(sourceSet: SourceSet, vararg options: Pair<String, String>) = run(listOf(classes to sourceSet), listOf(File(dir, "src")), *options)

        assertTrue("OrderPage.submit" in entries(SourceSet.MAIN, "scope" to "prod"))
        assertEquals("No entry points found.", entries(SourceSet.MAIN, "scope" to "test"))
        assertEquals("No entry points found.", entries(SourceSet.TEST))
        assertTrue("OrderPage.submit" in entries(SourceSet.TEST, "scope" to "test", "all" to "true"))
        assertTrue("OrderPage.submit" in entries(SourceSet.TEST, "scope" to "all", "all" to "true"))
        assertTrue("OrderPage.helper" in entries(SourceSet.TEST, "scope" to "all", "pattern" to "OrderPage.helper"))
    }
}
