package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.decisions.Rings
import no.f12.codenavigator.navigation.effects.EffectKinds
import no.f12.codenavigator.navigation.effects.EffectNode
import no.f12.codenavigator.navigation.effects.EffectsWalker
import no.f12.codenavigator.navigation.effects.OrderedCalls
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which choices count as deciding whether a change happens. */
class ChangePathsTest {

    @TempDir lateinit var dir: File

    private fun choices(body: String): List<String> {
        val source = "package p\nimport java.sql.Connection\nclass A(val c: Connection) {\n  fun save() { c.prepareStatement(\"insert\").executeUpdate() }\n  fun run(a: Int, b: String?) {\n$body\n  }\n}"
        val classes = listOf(KotlinSnippet.compile(dir, mapOf("A.kt" to source)))
        val graph = CallGraphBuilder.build(classes).data
        val functions = BranchScanner.scan(listOf(File(dir, "src/A.kt")))
        val walker = EffectsWalker(graph, OrderedCalls.scan(classes, graph.projectClasses()), EffectKinds.builtIn(includeReads = true), 10, functions, guards = true)
        return ChangePaths.of(walker.walk(MethodRef(ClassName("p.A"), "run")).nodes, Rings(emptyMap(), emptySet())).choices.map { it.label }
    }

    @Test
    fun `no choices before an unconditional change`() = assertEquals(emptyList(), choices("save()"))

    @Test
    fun `an if with changes in several arms is one choice`() =
        assertEquals(listOf("if (a > 1)"), choices("if (a > 1) save() else if (a > 0) save() else save()"))

    @Test
    fun `a change only in else belongs to the if`() = assertEquals(listOf("if (a > 1)"), choices("if (a > 1) println() else save()"))

    @Test
    fun `an early return counts for what comes after it, also when another arm returns`() {
        assertEquals(listOf("if (a > 1)"), choices("if (a > 1) return\nsave()"))
        assertEquals(listOf("if (a > 1)"), choices("if (a > 1) println() else return\nsave()"))
    }

    @Test
    fun `choices that don't lead to a change are left out`() =
        assertEquals(listOf("if (a > 2)"), choices("if (a > 1) println()\nif (a > 2) save()\nif (a > 3) return"))

    @Test
    fun `loops and try are no choices`() =
        assertEquals(emptyList(), choices("for (i in 1..a) { try { save() } catch (e: Exception) { println() } }"))

    @Test
    fun `a missing value that returns is a choice`() = assertEquals(1, choices("val x = b ?: return\nsave()").size)

    @Test
    fun `reads, commits and opening a connection are no changes`() {
        assertFalse(isChange("DB read", "java.sql.PreparedStatement", "executeQuery"))
        assertFalse(isChange("DB commit", "java.sql.Connection", "commit"))
        assertFalse(isChange("HTTP", "io.ktor.client.request.BuildersKt", "get"))
        assertFalse(isChange("File transfer", "org.apache.sshd.client.SshClient", "connect"))
        assertTrue(isChange("HTTP", "okhttp3.Call", "execute"))
        assertTrue(isChange("Signing", "p.SignatureService", "getSigned"))
    }

    private fun isChange(kind: String, owner: String, method: String) =
        Systems.isChange(EffectNode.Effect(kind, MethodRef(ClassName(owner), method), MethodRef(ClassName("p.A"), "run"), 1, null))
}
