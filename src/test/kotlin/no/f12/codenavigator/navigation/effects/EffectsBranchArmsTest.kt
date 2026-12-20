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

class EffectsBranchArmsTest {

    @TempDir lateinit var dir: File

    private fun effects(source: String, method: String): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn(), functions = BranchScanner.scan(listOf(File(dir, "src/A.kt"))))
        return EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.Svc"), method)))
            .lines().joinToString("\n") { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "").replace(Regex("""\s+:\d+$"""), "") }
    }

    @Test
    fun `an if expression assigned to a value keeps its else arm`() {
        val source = """
            package p
            import java.sql.Connection
            class Svc(private val c: Connection) {
                fun find(a: String) { c.commit() }
                fun find(a: Int) { c.rollback() }
                fun lookup(n: String?) {
                    val x = if (n == null) find(1) else find("a")
                }
            }
        """.trimIndent()

        assertEquals(
            """
            1. if (n == null)
            2.   DB rollback  Connection.rollback  (Svc.find)
            3. else
            4.   DB commit  Connection.commit  (Svc.find)
            """.trimIndent(),
            effects(source, "lookup"),
        )
    }

    @Test
    fun `a failure lambda of a Result is shown as a branch, not an unconditional step`() {
        val source = """
            package p
            import java.sql.Connection
            class Svc(private val c: Connection) {
                fun release() { c.rollback() }
                fun step(): Result<Int> = runCatching { 1 }
                fun complete() {
                    step().getOrElse { release(); 0 }
                    c.commit()
                }
            }
        """.trimIndent()

        assertEquals(
            """
            1. getOrElse { }
            2.   DB rollback  Connection.rollback  (Svc.release)
            3. DB commit  Connection.commit  (Svc.complete)
            """.trimIndent(),
            effects(source, "complete"),
        )
    }
}
