package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.impact.ChangeImpactAnalyzer
import no.f12.codenavigator.navigation.types.ClassName
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A call names the class it is made through (`ConcreteTask.buildOptions`), not the class that declares the method
 * (`BaseTask.buildOptions`). The call graph resolves it to the declaring class, through superclasses and interfaces at
 * any depth, so everything built on it (find-callers, impact, usages, call-paths, dead code) sees the caller.
 * Fixtures: test-project variants/inherited, compiled by the real Kotlin compiler.
 */
class InheritedCallersTest {

    private val graph = CallGraphBuilder.build(listOf(File("test-project/build/classes/kotlin/main"))).data
    private val pkg = "com.example.variants.inherited"
    private fun ref(cls: String, m: String) = MethodRef(ClassName("$pkg.$cls"), m)

    @Test
    fun `a method called through a subclass has its callers on the class that declares it`() {
        assertEquals(
            setOf(ref("ConcreteTask", "run"), ref("TaskRunner", "start")),
            graph.callersOf(ClassName("$pkg.BaseTask"), "buildOptions"),
        )
    }

    @Test
    fun `the subclass does not get a method it doesn't declare`() {
        assertTrue(graph.callersOf(ClassName("$pkg.ConcreteTask"), "buildOptions").isEmpty())
    }

    @Test
    fun `a call through a sub-interface is a call to the interface that declares the method`() {
        assertEquals(setOf(ref("SubPortUser", "use"), ref("PortUser", "use")), graph.callersOf(ClassName("$pkg.Port"), "op"))
    }

    @Test
    fun `every supertype is known, at any depth`() {
        assertEquals(
            setOf(ClassName("$pkg.AbstractBase"), ClassName("$pkg.Port"), ClassName("java.lang.Object")),
            graph.allSupertypesOf(ClassName("$pkg.Impl")),
        )
    }

    @Test
    fun `impact of an implementation reaches callers of the interface through an abstract base`() {
        val impact = ChangeImpactAnalyzer.analyze(graph, setOf(ref("Impl", "op")), maxDepth = 3)

        assertTrue(impact.impacted.map { it.method }.containsAll(listOf(ref("PortUser", "use"), ref("SubPortUser", "use"))), "${impact.impacted}")
    }

    @Test
    fun `callers of an implementation include callers through an interface its base class implements`() {
        val tree = CallTreeBuilder.build(graph, listOf(ref("Impl", "op")), maxDepth = 1, direction = CallDirection.CALLERS).single()

        assertTrue(tree.children.map { it.method }.containsAll(listOf(ref("PortUser", "use"), ref("SubPortUser", "use"))), "${tree.children.map { it.method }}")
    }
}
