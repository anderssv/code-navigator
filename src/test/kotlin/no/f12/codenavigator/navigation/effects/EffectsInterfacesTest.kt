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

/** Calls through an interface follow the production implementations; test fakes don't count. */
class EffectsInterfacesTest {

    @TempDir lateinit var dir: File

    private val main = """
        package p
        import java.sql.Connection
        interface Repo { fun save(c: Connection) }
        class SqlRepo : Repo { override fun save(c: Connection) { c.prepareStatement("insert").executeUpdate() } }
        class AuditRepo : Repo { override fun save(c: Connection) { c.prepareStatement("insert into audit").execute() } }
        interface Clock { fun now(): Long }
        class Service(private val repo: Repo, private val conn: Connection) { fun run() = repo.save(conn) }
        class Single(private val repo: SqlRepoPort, private val conn: Connection) { fun run() = repo.save(conn) }
        interface SqlRepoPort { fun save(c: Connection) }
        class SqlRepoAdapter : SqlRepoPort { override fun save(c: Connection) { c.commit() } }
    """.trimIndent()

    private val test = """
        package p
        import java.sql.Connection
        class FakeRepo : Repo { override fun save(c: Connection) { c.prepareStatement("fake").executeUpdate() } }
        class FakePort : SqlRepoPort { override fun save(c: Connection) {} }
    """.trimIndent()

    private fun effects(root: String): String {
        val mainClasses = KotlinSnippet.compile(File(dir, "main"), mapOf("A.kt" to main))
        val testClasses = KotlinSnippet.compile(File(dir, "test"), mapOf("B.kt" to test), classpath = listOf(mainClasses))
        val tagged = listOf(mainClasses to SourceSet.MAIN, testClasses to SourceSet.TEST)
        val graph = CallGraphBuilder.buildTagged(tagged).data
        val walker = EffectsWalker(graph, OrderedCalls.scan(tagged.map { it.first }, graph.projectClasses()), EffectKinds.builtIn())
        return EffectsFormatter.text(walker.walk(MethodRef(ClassName("p.$root"), "run"))).lines().joinToString("\n") { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "") }
    }

    @Test
    fun `one production implementation is followed, and the test one is mentioned`() {
        assertEquals(
            """
            1. SqlRepoPort.save → SqlRepoAdapter.save  (1 of 2 implementations; the other is in tests)
            2.   DB commit  Connection.commit  (SqlRepoAdapter.save)
            """.trimIndent(),
            effects("Single"),
        )
    }

    @Test
    fun `several production implementations are alternatives`() {
        assertEquals(
            """
            1. Repo.save → AuditRepo.save  (1 of 3 implementations; 2 in production, 1 in tests)
            2.   DB write  PreparedStatement.execute  (AuditRepo.save)
            3. Repo.save → SqlRepo.save  (1 of 3 implementations; 2 in production, 1 in tests)
            4.   DB write  PreparedStatement.executeUpdate  (SqlRepo.save)
            """.trimIndent(),
            effects("Service"),
        )
    }
}
