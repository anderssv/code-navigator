package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The compiler leaves no invoke instruction for an inline call, but it does leave a local variable named
 * `$i$f$<function>` in the caller and names the function's class in the caller's SMAP debug info. Those two
 * together are the call edge.
 */
class InlineCallSitesTest {

    private val graph = CallGraphBuilder.build(listOf(File("test-project/build/classes/kotlin/main"))).data
    private val facade = ClassName("com.example.variants.inlinecallers.InlineAccessKt")
    private val routes = ClassName("com.example.variants.inlinecallers.AdminRoutes")

    @Test
    fun `callers of an inline function are found from the inlining markers`() {
        assertEquals(
            setOf(MethodRef(routes, "handleEdit"), MethodRef(routes, "handleDelete"), MethodRef(facade, "usesOwnInline")),
            graph.callersOf(facade, "withPoll"),
        )
    }

    @Test
    fun `inline functions from libraries do not become project edges`() {
        assertTrue(graph.callersOf(ClassName("kotlin.collections.CollectionsKt"), "map").isEmpty())
    }
}
