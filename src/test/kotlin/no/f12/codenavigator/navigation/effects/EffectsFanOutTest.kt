package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertTrue

/** Interfaces with several implementations calling further interfaces: the walk must not grow exponentially. */
class EffectsFanOutTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a deep chain of interfaces with two implementations each finishes quickly`() {
        val levels = 30
        val source = buildString {
            appendLine("package p")
            for (i in 0 until levels) {
                appendLine("interface S$i { fun run(c: java.sql.Connection) }")
                val next = if (i + 1 < levels) "n.run(c)" else "c.commit()"
                val ctor = if (i + 1 < levels) "(private val n: S${i + 1})" else ""
                appendLine("class A$i$ctor : S$i { override fun run(c: java.sql.Connection) { $next } }")
                appendLine("class B$i$ctor : S$i { override fun run(c: java.sql.Connection) { $next } }")
            }
        }
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn(), maxDepth = 100)

        val result = assertTimeoutPreemptively<EffectsResult>(Duration.ofSeconds(20)) { walker.walk(MethodRef(ClassName("p.A0"), "run")) }

        assertTrue(EffectsFormatter.text(result).contains("Connection.commit"), EffectsFormatter.text(result))
    }
}
