package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A setup function with many lambdas, called from many places: one root, and each method's callers once. Before,
 * every lambda class named after the function was a root of its own tree, and the output ran out of memory.
 */
class LargeCallerTreeTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        class App { fun install() { listOf(1).forEach { println(it) }; Thread { println() }.start(); val f = { x: Int -> x + 1 }; f(1) } }
        class SetupA { fun a(app: App) = app.install() }
        class SetupB { fun b(app: App) = app.install() }
        class TestOne { fun t1() = SetupA().a(App()); fun t2() = SetupB().b(App()) }
        class TestTwo { fun t3() = SetupA().a(App()) }
    """.trimIndent()

    private val graph by lazy { CallGraphBuilder.build(listOf(KotlinSnippet.compile(dir, mapOf("A.kt" to source)))).data }

    @Test
    fun `a pattern naming a function finds the function, not the lambdas written in it`() {
        assertEquals(listOf(MethodRef(ClassName("p.App"), "install")), graph.findMethods("install"))
    }

    @Test
    fun `a method's callers are expanded once across the whole answer`() {
        val roots = listOf(MethodRef(ClassName("p.SetupA"), "a"), MethodRef(ClassName("p.SetupB"), "b"), MethodRef(ClassName("p.App"), "install"))
        val trees = CallTreeBuilder.build(graph, roots, maxDepth = 5, direction = CallDirection.CALLERS)

        fun all(n: CallTreeNode): List<CallTreeNode> = listOf(n) + n.children.flatMap(::all)
        val expanded = trees.flatMap(::all).filter { it.children.isNotEmpty() }.map { it.method }
        assertEquals(expanded.distinct(), expanded, "expanded more than once")
        assertTrue(trees.flatMap(::all).any { it.shownAbove }, "a repeated method isn't marked")
    }
}
