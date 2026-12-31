package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.TestClassWriter
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.Opcodes
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class FindUsagesScopeTest {

    @TempDir lateinit var dir: File

    @Test
    fun `scope leaves out implementations in the other source set`() {
        val main = File(dir, "main").apply { mkdirs() }
        val test = File(dir, "test").apply { mkdirs() }
        TestClassWriter.writeClassFile(main, "p/Orders", "Orders.kt", access = Opcodes.ACC_PUBLIC or Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT)
        TestClassWriter.writeClassFile(main, "p/JdbcOrders", "JdbcOrders.kt", interfaces = arrayOf("p/Orders"))
        TestClassWriter.writeClassFile(test, "p/OrdersFake", "OrdersFake.kt", interfaces = arrayOf("p/Orders"))

        fun implementations(scope: String) = FindUsagesOrchestrator.run(
            FindUsagesConfig.parse(mapOf("type" to "p.Orders", "scope" to scope)),
            listOf(main to SourceSet.MAIN, test to SourceSet.TEST), File(dir, "cache"),
        ).implementations.map { it.className.simpleName() }.toSet()

        assertEquals(setOf("JdbcOrders", "OrdersFake"), implementations("all"))
        assertEquals(setOf("JdbcOrders"), implementations("prod"))
        assertEquals(setOf("OrdersFake"), implementations("test"))
    }
}
