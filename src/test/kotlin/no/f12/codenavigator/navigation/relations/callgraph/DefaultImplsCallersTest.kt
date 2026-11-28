package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Interfaces compiled with `-jvm-default=disable` (Kotlin < 2.2's default): bodies and `$default` live in `DefaultImpls`. */
class DefaultImplsCallersTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        interface Repo { fun find(id: Int, deep: Boolean = false): String = "x" }
        class RepoImpl : Repo
        class User(private val r: Repo) {
            fun usesDefault() = r.find(1)
            fun usesAll() = r.find(1, true)
        }
    """.trimIndent()

    @Test
    fun `a call relying on a default argument is a caller of the interface method`() {
        val graph = CallGraphBuilder.build(listOf(KotlinSnippet.compile(dir, mapOf("A.kt" to source), "-jvm-default=disable"))).data
        val callers = graph.callersOf(ClassName("p.Repo"), "find")

        assertTrue(MethodRef(ClassName("p.User"), "usesDefault") in callers, "$callers")
        assertTrue(MethodRef(ClassName("p.User"), "usesAll") in callers, "$callers")
    }
}
