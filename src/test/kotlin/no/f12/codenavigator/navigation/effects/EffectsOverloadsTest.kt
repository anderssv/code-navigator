package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Overloads share a name but not a body: each call runs the one with its signature. */
class EffectsOverloadsTest {

    @TempDir lateinit var dir: File

    @Test
    fun `overloads of one name keep their own effects`() {
        val source = """
            package p
            import java.sql.Connection
            class Dao(private val c: Connection) {
                fun run() { save(1); save("x") }
                fun save(n: Int) { c.prepareStatement("a").executeUpdate(); c.commit() }
                fun save(s: String) { c.rollback() }
            }
        """.trimIndent()
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn())

        val text = EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.Dao"), "run")))

        assertFalse("shown above" in text, text)
        assertEquals(listOf("DB write", "DB commit", "DB rollback"), text.lines().mapNotNull { Regex("(DB \\w+)").find(it)?.value }, text)
    }

    @Test
    fun `an overload calling another overload is not a cycle`() {
        val source = """
            package p
            import java.sql.Connection
            class Dao(private val c: Connection) {
                fun run() { save(1) }
                fun save(n: Int) { c.rollback(); save("x") }
                fun save(s: String) { c.commit() }
            }
        """.trimIndent()
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn())

        val text = EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.Dao"), "run")))

        assertEquals(listOf("DB rollback", "DB commit"), text.lines().mapNotNull { Regex("(DB \\w+)").find(it)?.value }, text)
    }
}

class EffectsDepthTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a walk stopped by the depth limit says so, also when it found nothing`() {
        val source = "package p\nclass C(private val c: java.sql.Connection) {\n    fun a() = b()\n    fun b() = d()\n    fun d() = e()\n    fun e() = c.commit()\n}\n"
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn(), maxDepth = 1)

        val result = walker.walk(MethodRef(ClassName("p.C"), "a"))
        val text = EffectsFormatter.output(EffectsOutput(listOf(result), listOf("DB commit"), "p.C.a", emptyList(), null), no.f12.codenavigator.config.OutputFormat.TEXT)

        assertEquals(true, "Cut short: calls below the depth limit" in text, text)
    }
}

class EffectsShownAboveTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a repeated method points at the step where its effects are`() {
        val source = "package p\nclass C(private val c: java.sql.Connection) {\n    fun run() { c.commit(); w(); w() }\n    fun w() { c.rollback() }\n}\n"
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn())

        val text = EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.C"), "run")))

        assertEquals(true, "C.w  (effects shown above, step 2)" in text, text)
    }
}
