package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.testsupport.KotlinSnippet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** A method's side effects in execution order, with the lambdas they run in as named levels. JDK APIs only. */
class EffectsWalkerTest {

    @TempDir lateinit var dir: File

    private val source = """
        package p
        import java.net.URI
        import java.net.http.HttpClient
        import java.net.http.HttpRequest
        import java.net.http.HttpResponse
        import java.sql.Connection

        class Tx(private val conn: Connection) {
            fun <T> withNewTransaction(block: (Connection) -> T): T {
                conn.autoCommit = false
                val result = block(conn)
                conn.commit()
                return result
            }
        }
        class Repo {
            fun insert(c: Connection) = c.prepareStatement("insert into users values (1)").executeUpdate()
            fun count(c: Connection) = c.prepareStatement("select count(*) from users").executeQuery()
        }
        class Signer(private val http: HttpClient) {
            fun sign() = http.send(HttpRequest.newBuilder(URI("http://signer/api/sign")).build(), HttpResponse.BodyHandlers.discarding())
        }
        class Background(private val signer: Signer) {
            fun later() { kotlin.concurrent.thread { signer.sign() } }
        }
        class Service(private val tx: Tx, private val repo: Repo, private val signer: Signer) {
            fun handle() {
                tx.withNewTransaction { c -> repo.count(c); repo.insert(c) }
                signer.sign()
            }
        }
    """.trimIndent()

    private fun effects(includeReads: Boolean = false, root: String = "Service.handle"): String {
        val classes = KotlinSnippet.compile(dir, mapOf("A.kt" to source))
        val graph = CallGraphBuilder.build(listOf(classes)).data
        val calls = OrderedCalls.scan(listOf(classes), graph.projectClasses())
        val result = EffectsWalker(graph, calls, EffectKinds.builtIn(includeReads)).walk(MethodRef(ClassName("p." + root.substringBefore('.')), root.substringAfter('.')))
        return EffectsFormatter.text(result).lines().joinToString("\n") { it.replace(Regex("""\s+\S+\.kt:\d+$"""), "") }
    }

    @Test
    fun `effects come in execution order, inside the lambda levels they run in`() {
        assertEquals(
            """
            1. withNewTransaction { }
            2.   DB write  PreparedStatement.executeUpdate  (Repo.insert)
            3.   DB commit  Connection.commit  (Tx.withNewTransaction)
            4. HTTP  HttpClient.send  http://signer/api/sign  (Signer.sign)
            """.trimIndent(),
            effects(),
        )
    }

    @Test
    fun `reads are left out unless asked for`() {
        assertEquals(
            "2.   DB read  PreparedStatement.executeQuery  (Repo.count)",
            effects(includeReads = true).lines()[1],
        )
    }

    @Test
    fun `a library function taking a lambda is a level holding the lambda's effects`() {
        assertEquals(
            """
            1. thread { }
            2.   HTTP  HttpClient.send  http://signer/api/sign  (Signer.sign)
            """.trimIndent(),
            effects(root = "Background.later"),
        )
    }
}
