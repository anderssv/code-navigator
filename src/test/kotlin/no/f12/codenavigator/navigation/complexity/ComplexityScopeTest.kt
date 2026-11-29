package no.f12.codenavigator.navigation.complexity

import no.f12.codenavigator.navigation.Call
import no.f12.codenavigator.navigation.TestClassWriter
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** `--scope=prod` complexity counts production callers only. */
class ComplexityScopeTest {

    @TempDir lateinit var dir: File

    @Test
    fun `test callers don't count towards fan-in with scope prod`() {
        val main = File(dir, "main").apply { mkdirs() }
        val test = File(dir, "test").apply { mkdirs() }
        TestClassWriter.writeClassWithCalls(main, "com/x/Service", "Service.kt", "run", emptyList())
        TestClassWriter.writeClassWithCalls(main, "com/x/Api", "Api.kt", "handle", listOf(Call("com/x/Service", "run", "()V")))
        TestClassWriter.writeClassWithCalls(test, "com/x/ServiceTest", "ServiceTest.kt", "test", listOf(Call("com/x/Service", "run", "()V")))
        val tagged = listOf(main to SourceSet.MAIN, test to SourceSet.TEST)

        val prod = ComplexityOrchestrator.run(ComplexityConfig.parse(mapOf("pattern" to "Service", "scope" to "prod")), tagged, File(dir, "cache"))
        val all = ComplexityOrchestrator.run(ComplexityConfig.parse(mapOf("pattern" to "Service", "scope" to "all")), tagged, File(dir, "cache"))

        assertEquals(1, prod.results.single { it.className.value == "com.x.Service" }.fanIn)
        assertEquals(2, all.results.single { it.className.value == "com.x.Service" }.fanIn)
    }
}
