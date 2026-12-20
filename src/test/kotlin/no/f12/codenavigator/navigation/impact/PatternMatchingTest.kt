package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** `Class.method` finds the method as written, however the compiler spelled it. */
class PatternMatchingTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        @JvmInline value class Id(val v: String)
        class Svc { fun find(id: Id): Int = 1 }
        class Well { companion object { fun load(): Int = 1 } }
        class Outer { class Inner { fun go() = 1 } }
    """.trimIndent()

    private fun seeds(pattern: String): List<String> {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder.build(listOf(classes)).data
        return ChangeImpactOrchestrator.seeds(pattern, emptyList(), null, graph, listOf(classes), dir, mutableListOf()).methods.map { it.qualifiedName }
    }

    @Test
    fun `a method with a value class parameter is found by its written name`() {
        assertEquals(1, seeds("Svc.find").size)
    }

    @Test
    fun `a companion method is found on its outer class`() {
        assertEquals(listOf("p.Well\$Companion.load"), seeds("Well.load"))
    }

    @Test
    fun `a companion method is found with Companion written out`() {
        assertEquals(listOf("p.Well\$Companion.load"), seeds("Well.Companion.load"))
    }

    @Test
    fun `a nested class is found with a dot`() {
        assertEquals(listOf("p.Outer\$Inner.go"), seeds("Outer.Inner.go"))
    }
}
