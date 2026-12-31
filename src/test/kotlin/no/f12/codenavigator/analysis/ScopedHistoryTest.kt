package no.f12.codenavigator.analysis

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.*
import no.f12.codenavigator.navigation.deadcode.DeadCodeConfig
import no.f12.codenavigator.navigation.dsm.BalanceConfig
import no.f12.codenavigator.navigation.dsm.BalanceOrchestrator
import no.f12.codenavigator.navigation.metrics.MetricsConfig
import no.f12.codenavigator.navigation.metrics.MetricsOrchestrator
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** --scope on everything that reads git history: two commits, each touching two production files and a test. */
class ScopedHistoryTest {

    @TempDir lateinit var dir: File

    private val roots get() = listOf(File(dir, "src/main/kotlin") to SourceSet.MAIN, File(dir, "src/test/kotlin") to SourceSet.TEST)

    private fun git(vararg args: String) = ProcessBuilder(listOf("git", "-c", "user.name=T", "-c", "user.email=t@t", "-c", "commit.gpgSign=false") + args)
        .directory(dir).redirectErrorStream(true).start().waitFor()

    @BeforeEach
    fun history() {
        git("init", "-q")
        repeat(2) { i ->
            for ((path, pkg) in listOf("main/kotlin/a/A" to "a", "main/kotlin/b/B" to "b", "test/kotlin/b/BTest" to "b")) {
                File(dir, "src/$path.kt").apply { parentFile.mkdirs() }.writeText("package $pkg\n// $i\n")
            }
            git("add", "."); git("commit", "-qm", "c$i")
        }
    }

    @Test
    fun `the log holds the files in scope`() {
        fun files(scope: Scope) = GitLogRunner.run(dir, java.time.LocalDate.of(2000, 1, 1), scope = scope, sourceRoots = roots)
            .flatMap { c -> c.files.map { it.path.substringAfterLast('/') } }.toSet()

        assertEquals(setOf("A.kt", "B.kt", "BTest.kt"), files(Scope.ALL))
        assertEquals(setOf("A.kt", "B.kt"), files(Scope.PROD))
        assertEquals(setOf("BTest.kt"), files(Scope.TEST))
    }

    @Test
    fun `coupling pairs files in scope`() {
        fun pairs(scope: String) = CouplingOrchestrator.run(
            ChangeCouplingConfig.parse(mapOf("scope" to scope, "min-shared-revs" to "2")), dir, roots,
        ).size

        assertEquals(3, pairs("all"))
        assertEquals(1, pairs("prod"))
    }

    @Test
    fun `a package's volatility counts the files in scope`() {
        fun revisions(scope: String) = VolatilityOrchestrator.run(VolatilityConfig.parse(mapOf("scope" to scope)), dir, roots)
            .entries.associate { it.packageName to it.revisions }

        assertEquals(mapOf("a" to 2, "b" to 4), revisions("all"))
        assertEquals(mapOf("a" to 2, "b" to 2), revisions("prod"))
        assertEquals(mapOf("b" to 2), revisions("test"))
    }

    @Test
    fun `metrics and balance leave test changes out of production numbers`() {
        val classes = File(dir, "classes").apply { mkdirs() }
        TestClassWriter.writeClassWithCalls(classes, "a/A", "A.kt", "run", listOf(Call("b/B", "run", "()V")))
        TestClassWriter.writeClassWithCalls(classes, "b/B", "B.kt", "run", emptyList())

        fun hotspots(scope: String) = MetricsOrchestrator.run(
            MetricsConfig.parse(mapOf("scope" to scope)), DeadCodeConfig.parse(emptyMap()), listOf(classes to SourceSet.MAIN), emptyList(), File(dir, "cache"), dir, roots,
        ).result.topHotspots.map { it.file.substringAfterLast('/') }.toSet()
        fun volatility(scope: String) = BalanceOrchestrator.run(
            BalanceConfig.parse(mapOf("scope" to scope)), listOf(classes), File(dir, "skipped.txt"), dir, ProjectConfig.EMPTY, roots,
        ).result!!.entries.single().targetVolatility

        assertEquals(setOf("A.kt", "B.kt", "BTest.kt"), hotspots("all"))
        assertEquals(setOf("A.kt", "B.kt"), hotspots("prod"))
        assertEquals(4, volatility("all"))
        assertEquals(2, volatility("prod"))
    }
}
