package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Library calls behind a project type, and libraries that do I/O but have no effect rule. */
class LibraryEffectsTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.net.Socket
        import java.sql.PreparedStatement

        interface Statements : PreparedStatement { override fun executeUpdate(): Int }
        abstract class Audited : PreparedStatement { fun audit() = executeUpdate() }
        interface Marker { fun executeUpdate(): Int }
        class Own(private val delegate: PreparedStatement) : PreparedStatement by delegate { override fun executeUpdate() = 1 }

        abstract class Base(protected val c: java.sql.Connection) { open fun end() = c.commit() }
        class Keeps(c: java.sql.Connection) : Base(c)
        abstract class Replaced(protected val c: java.sql.Connection) { open fun end() = c.commit() }
        class Replaces(c: java.sql.Connection) : Replaced(c) { override fun end() = c.rollback() }

        class Uses(private val s: Statements, private val a: Audited, private val m: Marker, private val o: Own, private val socket: Socket, private val base: Base, private val replaced: Replaced) {
            fun base() = base.end()
            fun replaced() = replaced.end()
            fun declared() = s.executeUpdate()
            fun inherited() = s.executeBatch()
            fun fromAbstract() = a.audit()
            fun unrelated() = m.executeUpdate()
            fun ownBody() = o.executeUpdate()
            fun socket() { socket.setSoTimeout(1); socket.getOutputStream().write(1); socket.close() }
        }
    """.trimIndent()

    private fun result(method: String, kinds: EffectKinds = EffectKinds.builtIn()): EffectsResult {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        return EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), kinds).walk(MethodRef(ClassName("p.Uses"), method))
    }

    private fun kindsIn(method: String): List<String> {
        fun kinds(nodes: List<EffectNode>): List<String> = nodes.flatMap {
            when (it) {
                is EffectNode.Effect -> listOf(it.kind)
                is EffectNode.Implementation -> kinds(it.children)
                else -> emptyList()
            }
        }
        return kinds(result(method).nodes)
    }

    @Test
    fun `a call on a project type that inherits from a library type is the library's call`() {
        assertEquals(listOf("DB write"), kindsIn("declared"))
        assertEquals(listOf("DB write"), kindsIn("inherited"))
        assertEquals(listOf("DB write"), kindsIn("fromAbstract"))
    }

    @Test
    fun `a body written in an abstract class counts unless every implementation replaces it`() {
        assertEquals(listOf("DB commit"), kindsIn("base"))
        assertEquals(listOf("DB rollback"), kindsIn("replaced"))
    }

    @Test
    fun `the same name on an unrelated type, or with the project's own body, is not`() {
        assertEquals(emptyList(), kindsIn("unrelated"))
        assertEquals(emptyList(), kindsIn("ownBody"))
    }

    @Test
    fun `an I O library without a rule is named with the calls, so a gap doesn't look like no effects`() {
        val result = result("socket")

        assertEquals(
            "No effect rule for these libraries, which do I/O (declare the calls that change something in cnav-config.json \"effects\"): Java sockets (Uses.socket calls Socket.setSoTimeout, Socket.getOutputStream, Socket.close)",
            EffectsFormatter.librariesNote(result),
        )
        val json = EffectsFormatter.output(EffectsOutput(listOf(result), emptyList(), "", emptyList(), null), OutputFormat.JSON)
        assertTrue("\"librariesWithoutRule\":[{\"library\":\"Java sockets\",\"in\":\"p.Uses.socket\",\"calls\":[\"java.net.Socket.setSoTimeout\"," in json, json)
    }

    @Test
    fun `a library the project declares effects for is covered`() {
        val declared = EffectKind("Signing", emptyList(), listOf("java.net.Socket.getOutputStream"))

        assertEquals(null, EffectsFormatter.librariesNote(result("socket", EffectKinds(EffectKinds.builtIn().kinds + declared))))
    }
}
