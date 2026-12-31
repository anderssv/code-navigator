package no.f12.codenavigator.analysis

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Package volatility sums every changed file, not only the 50 most changed ones. */
class VolatilityAllFilesTest {

    @TempDir lateinit var dir: File

    private fun git(vararg args: String) = ProcessBuilder(listOf("git", "-c", "user.name=T", "-c", "user.email=t@t", "-c", "commit.gpgSign=false") + args)
        .directory(dir).redirectErrorStream(true).start().waitFor()

    @Test
    fun `every package with changes has its volatility`() {
        git("init", "-q")
        repeat(60) { i -> File(dir, "src/main/kotlin/p$i/F.kt").apply { parentFile.mkdirs() }.writeText("package p$i\n") }
        git("add", "."); git("commit", "-qm", "c")

        val result = VolatilityOrchestrator.run(VolatilityConfig.parse(emptyMap()).copy(top = Int.MAX_VALUE), dir, emptyList())

        assertEquals(60, result.entries.size)
    }
}
