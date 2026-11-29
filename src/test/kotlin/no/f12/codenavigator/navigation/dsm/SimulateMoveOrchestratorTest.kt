package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.Call
import no.f12.codenavigator.navigation.TestClassWriter
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** simulate-move end to end on compiled classes, as both build tools run it. */
class SimulateMoveOrchestratorTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a move that turns a call inside a package into a cycle is reported, as json`() {
        val classes = File(dir, "classes").apply { mkdirs() }
        TestClassWriter.writeClassWithCalls(classes, "com/x/p/A", "A.kt", "run", listOf(Call("com/x/p/B", "run", "()V")))
        TestClassWriter.writeClassWithCalls(classes, "com/x/p/B", "B.kt", "run", listOf(Call("com/x/q/C", "run", "()V")))
        TestClassWriter.writeClassWithCalls(classes, "com/x/q/C", "C.kt", "run", emptyList())
        val config = SimulateMoveConfig.parse(mapOf("type" to "A", "to-package" to "com.x.q", "format" to "json"))

        val output = SimulateMoveOrchestrator.output(config, "A", listOf(classes to SourceSet.MAIN), emptyList(), File(dir, "skipped.txt"))

        assertTrue(output.contains("\"cyclesAfter\":1") && output.contains("\"addedCycles\":[[\"com.x.p\",\"com.x.q\"]]"), output)
    }
}
