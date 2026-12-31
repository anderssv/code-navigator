package no.f12.codenavigator.navigation.metrics

import no.f12.codenavigator.navigation.Call
import no.f12.codenavigator.navigation.TestClassWriter
import no.f12.codenavigator.navigation.deadcode.DeadCodeConfig
import no.f12.codenavigator.navigation.rank.RankedType
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The health snapshot's numbers mean what they say. */
class MetricsNumbersTest {

    @TempDir lateinit var dir: File

    @Test
    fun `packages counts the project's packages, not the ones it calls into`() {
        val classes = File(dir, "classes").apply { mkdirs() }
        TestClassWriter.writeClassWithCalls(classes, "com/example/a/A", "A.kt", "run", listOf(Call("java/lang/String", "valueOf", "(I)Ljava/lang/String;"), Call("com/example/b/B", "run", "()V")))
        TestClassWriter.writeClassWithCalls(classes, "com/example/b/B", "B.kt", "run", listOf(Call("kotlin/io/ConsoleKt", "println", "(Ljava/lang/Object;)V")))
        ProcessBuilder("git", "init", "-q").directory(dir).start().waitFor()

        val result = MetricsOrchestrator.run(MetricsConfig.parse(emptyMap()), DeadCodeConfig.parse(emptyMap()), listOf(classes to SourceSet.MAIN), emptyList(), File(dir, "cache"), dir, emptyList()).result

        assertEquals(2, result.packageCount)
    }

    @Test
    fun `the most depended-on and most dependent types, since average fan-in always equals average fan-out`() {
        val ranked = listOf(
            RankedType(ClassName("p.Hub"), 0.5, inDegree = 10, outDegree = 1),
            RankedType(ClassName("p.Busy"), 0.3, inDegree = 0, outDegree = 7),
        )

        val result = MetricsBuilder.build(emptyList(), ranked, 0, emptyList(), emptyList())

        assertEquals(10, result.maxFanIn)
        assertEquals(7, result.maxFanOut)
        assertEquals(4.0, result.averageFanOut)
    }
}
