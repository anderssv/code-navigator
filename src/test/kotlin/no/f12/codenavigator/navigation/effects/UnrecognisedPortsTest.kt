package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A port whose production implementation calls a library cnav doesn't know (an HSM, an SMS gateway) is likely a
 * domain effect: it is named, so it can be declared in cnav-config.json. Reads and plumbing are not.
 */
class UnrecognisedPortsTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.sql.Connection
        interface JwsSigner { fun signJws(payload: ByteArray): ByteArray }
        class HsmJwsSigner(private val key: java.security.PrivateKey) : JwsSigner {
            override fun signJws(payload: ByteArray): ByteArray =
                java.security.Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(payload) }.sign()
        }
        interface Users { fun find(c: Connection): Int }
        class SqlUsers : Users { override fun find(c: Connection) = c.prepareStatement("select 1").executeQuery().getInt(1) }
        class Approve(private val conn: Connection, private val signer: JwsSigner, private val users: Users) {
            fun run() { users.find(conn); conn.commit(); signer.signJws(byteArrayOf()) }
        }
    """.trimIndent()

    @Test
    fun `ports into unknown libraries are named, reads are not`() {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val result = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn())
            .walk(MethodRef(ClassName("p.Approve"), "run"))

        assertEquals(listOf("p.JwsSigner.signJws → p.HsmJwsSigner.signJws"), result.unrecognisedPorts.map { "${it.port.qualifiedName} → ${it.implementation.qualifiedName}" })
        assertEquals(
            "Calls into libraries with no recognised effect (declare them in cnav-config.json \"effects\" if they change something outside): " +
                "JwsSigner.signJws → HsmJwsSigner.signJws (calls Signature.initSign, Signature.update, Signature.sign, …)",
            EffectsFormatter.text(result).lines().last(),
        )
    }

    @Test
    fun `a concrete class calling a client library is named, with the client call first`() {
        val src = """
            package p
            class Notifier { fun notify(u: java.net.URL) { val c = u.openConnection(); c.connect() } }
            class Approve(private val n: Notifier) { fun run() { n.notify(java.net.URL("http://x")) } }
        """.trimIndent()
        val classes = KotlinSnippet.compile(File(dir, "c"), mapOf("A.kt" to src))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val result = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn())
            .walk(MethodRef(ClassName("p.Approve"), "run"))

        assertEquals(
            "Calls into libraries with no recognised effect (declare them in cnav-config.json \"effects\" if they change something outside): Notifier.notify (calls URLConnection.connect, URL.openConnection)",
            EffectsFormatter.text(result).lines().last(),
        )
    }

    @Test
    fun `a port whose known effect lies below the depth limit is cut, not unrecognised`() {
        val src = """
            package p
            interface Store { fun save() }
            class JdbcStore(private val c: java.sql.Connection, private val u: java.net.URLConnection) : Store { override fun save() { u.connect(); Deep().a(Tx(c)) } }
            interface Commits { fun end() }
            class Tx(private val c: java.sql.Connection) : Commits { override fun end() = c.commit() }
            class Deep { fun a(t: Commits) = t.end() }
            class Approve(private val s: Store) { fun run() { s.save() } }
        """.trimIndent()
        val classes = KotlinSnippet.compile(File(dir, "d"), mapOf("A.kt" to src))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val result = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn(), maxDepth = 2)
            .walk(MethodRef(ClassName("p.Approve"), "run"))

        assertEquals(true to emptyList(), result.cutAtDepth to result.unrecognisedPorts)
    }

    @Test
    fun `a function that calls itself, as every suspend function does in bytecode, is not unrecognised`() {
        val src = """
            package p
            class Retry(private val c: java.sql.Connection, private val u: java.net.URLConnection) { fun save(n: Int) { u.connect(); if (n > 0) save(n - 1); c.commit() } }
            class Approve(private val s: Retry) { fun run() { s.save(3) } }
        """.trimIndent()
        val classes = KotlinSnippet.compile(File(dir, "e"), mapOf("A.kt" to src))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val result = EffectsWalker(graph, OrderedCalls.scan(listOf(classes), graph.projectClasses()), EffectKinds.builtIn()).walk(MethodRef(ClassName("p.Approve"), "run"))

        assertEquals(emptyList(), result.unrecognisedPorts)
    }
}
