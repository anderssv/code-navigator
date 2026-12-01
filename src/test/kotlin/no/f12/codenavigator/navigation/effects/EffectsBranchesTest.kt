package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Effects under the conditions and loops they run in, read from the source. */
class EffectsBranchesTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.sql.Connection

        class Tx(private val conn: Connection) {
            fun <T> inTransaction(block: () -> T): T { val r = block(); conn.commit(); return r }
        }
        class Orders(private val conn: Connection, private val tx: Tx) {
            fun upsert(existing: String?) {
                tx.inTransaction {
                    when (existing) {
                        null -> conn.prepareStatement("insert").executeUpdate()
                        else -> conn.prepareStatement("update").executeUpdate()
                    }
                }
            }
            fun save(signed: Boolean, lines: List<String>) {
                tx.inTransaction {
                    conn.prepareStatement("insert into orders").executeUpdate()
                    for (line in lines) {
                        conn.prepareStatement("insert into lines").executeUpdate()
                    }
                }
                if (signed) {
                    conn.prepareStatement("update orders set signed = 1").executeUpdate()
                } else {
                    conn.rollback()
                }
            }
        }
    """.trimIndent()

    private fun effects(withSource: Boolean, method: String = "save"): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val functions = if (withSource) BranchScanner.scan(listOf(File(dir, "src/A.kt"))) else emptyList()
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn(), functions = functions)
        return EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.Orders"), method)))
            .lines().joinToString("\n") { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "").replace(Regex("""\s+:\d+$"""), "") }
    }

    @Test
    fun `effects are shown under the conditions and loops they run in`() {
        assertEquals(
            """
            1. inTransaction { }
            2.   DB write  PreparedStatement.executeUpdate  (Orders.save)
            3.   for (line in lines)
            4.     DB write  PreparedStatement.executeUpdate  (Orders.save)
            5.   DB commit  Connection.commit  (Tx.inTransaction)
            6. if (signed)
            7.   DB write  PreparedStatement.executeUpdate  (Orders.save)
            8. else
            9.   DB rollback  Connection.rollback  (Orders.save)
            """.trimIndent(),
            effects(withSource = true),
        )
    }

    @Test
    fun `without source the order is the bytecode's and the output says so`() {
        val text = effects(withSource = false)

        assertEquals(6, text.lines().count { it.matches(Regex("""\d+\. .*""")) })
        assertEquals(true, text.lines().last().startsWith("No source for"), text)
    }

    @Test
    fun `a when inside a lambda keeps its heading`() {
        assertEquals(
            """
            1. inTransaction { }
            2.   when (existing)
            3.     null ->
            4.       DB write  PreparedStatement.executeUpdate  (Orders.upsert)
            5.     else ->
            6.       DB write  PreparedStatement.executeUpdate  (Orders.upsert)
            7.   DB commit  Connection.commit  (Tx.inTransaction)
            """.trimIndent(),
            effects(withSource = true, method = "upsert"),
        )
    }
}
