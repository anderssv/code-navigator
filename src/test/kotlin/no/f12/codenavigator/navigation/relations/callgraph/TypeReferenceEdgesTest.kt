package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** A class used only in `is`, `as` or `catch` is still used. */
class TypeReferenceEdgesTest {

    @TempDir lateinit var dir: File

    private fun callers(cls: String, source: String): Set<String> {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        return graph.callersOf(ClassName(cls), "<class-literal>").map { it.qualifiedName }.toSet()
    }

    @Test
    fun `is-check`() {
        assertEquals(setOf("p.U.f"), callers("p.E", "package p\nclass E\nclass U { fun f(x: Any) = x is E }\n"))
    }

    @Test
    fun `cast`() {
        assertEquals(setOf("p.U.f"), callers("p.E", "package p\nclass E { fun m() = 1 }\nclass U { fun f(x: Any) = (x as E).m() }\n"))
    }

    @Test
    fun `catch`() {
        assertEquals(setOf("p.U.f"), callers("p.E", "package p\nclass E : Exception()\nclass U { fun f() { try { println() } catch (e: E) { } } }\n"))
    }
}
