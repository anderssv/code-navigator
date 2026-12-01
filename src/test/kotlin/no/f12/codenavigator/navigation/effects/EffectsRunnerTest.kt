package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The common shape of a transaction runner: an interface, a production implementation that runs the block inside
 * another library lambda (withContext, here a CompletableFuture) and commits after it, and a test fake.
 */
class EffectsRunnerTest {

    @TempDir lateinit var dir: File

    private val main = """
        package p
        import java.sql.Connection
        interface Runner { fun <T> inTx(block: (Connection) -> T): T }
        class JdbcRunner(private val conn: Connection) : Runner {
            override fun <T> inTx(block: (Connection) -> T): T = java.util.concurrent.CompletableFuture.supplyAsync {
                conn.autoCommit = false
                block(conn).also { conn.commit() }
            }.join()
        }
        class Repo { fun insert(c: Connection) = c.prepareStatement("insert").executeUpdate() }
        class Service(private val runner: Runner, private val repo: Repo) {
            fun handle() { runner.inTx { c -> repo.insert(c) } }
        }
    """.trimIndent()

    private val test = "package p\nclass FakeRunner : Runner { override fun <T> inTx(block: (java.sql.Connection) -> T): T = TODO() }\n"

    @Test
    fun `the block runs where the implementation calls it, inside its own lambda, before its commit`() {
        val mainClasses = KotlinSnippet.compile(File(dir, "main"), mapOf("A.kt" to main))
        val testClasses = KotlinSnippet.compile(File(dir, "test"), mapOf("B.kt" to test), classpath = listOf(mainClasses))
        val tagged = listOf(mainClasses to SourceSet.MAIN, testClasses to SourceSet.TEST)
        val graph = CallGraphBuilder.buildTagged(tagged).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(tagged.map { it.first }, graph.projectClasses()), EffectKinds.builtIn())

        val text = EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.Service"), "handle"))).lines().joinToString("\n") { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "") }

        assertEquals(
            """
            1. inTx { }
            2.   Runner.inTx → JdbcRunner.inTx  (1 of 2 implementations; the other is in tests)
            3.     supplyAsync { }
            4.       DB write  PreparedStatement.executeUpdate  (Repo.insert)
            5.       DB commit  Connection.commit  (JdbcRunner.inTx)
            """.trimIndent(),
            text,
        )
    }
}
