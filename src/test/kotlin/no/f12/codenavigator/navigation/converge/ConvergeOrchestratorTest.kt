package no.f12.codenavigator.navigation.converge

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.analysis.FileChange
import no.f12.codenavigator.analysis.GitCommit
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.*
import no.f12.codenavigator.navigation.dsm.RingsAnalysis
import no.f12.codenavigator.navigation.dsm.RingsOrchestrator
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConvergeOrchestratorTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var classesDir: File
    private lateinit var taggedDirs: List<Pair<File, SourceSet>>
    private lateinit var reportFile: File
    private lateinit var cacheFile: File
    private lateinit var projectDir: File

    private fun config(
        mode: ConvergeMode = ConvergeMode.INTERSECT,
        minSharedRevs: Int = 5,
        minCoupling: Int = 30,
        top: Int = 50,
        exclude: Regex? = null,
    ) = ConvergeConfig(
        mode = mode,
        packageFilter = null,
        exclude = exclude,
        after = LocalDate.of(2000, 1, 1),
        minSharedRevs = minSharedRevs,
        minCoupling = minCoupling,
        maxChangesetSize = 30,
        followRenames = true,
        top = top,
        scope = Scope.ALL,
        format = OutputFormat.TEXT,
    )

    private fun coupledCommits(pathA: String, pathB: String, count: Int = 5): List<GitCommit> =
        (1..count).map { i ->
            GitCommit(
                "commit-$i",
                LocalDate.of(2024, 1, 1).plusDays(i.toLong()),
                "Author",
                listOf(FileChange(1, 0, pathA), FileChange(1, 0, pathB)),
            )
        }

    @BeforeEach
    fun setUp() {
        classesDir = tempDir.resolve("classes").toFile()
        classesDir.mkdirs()
        taggedDirs = listOf(classesDir to SourceSet.MAIN)
        reportFile = tempDir.resolve("skipped.txt").toFile()
        cacheFile = tempDir.resolve(no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache.FILE_NAME).toFile()
        projectDir = tempDir.resolve("project").toFile().apply { mkdirs() }
    }

    @Test
    fun `structural and coupling agreement on the same pair yields ACT_NOW`() {
        // Bidirectional dependency = both a package cycle and a ring PEER violation.
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/api/Controller", "Controller.kt",
            "handle", listOf(Call("com/example/service/Service", "process", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/service/Service", "Service.kt",
            "process", listOf(Call("com/example/api/Controller", "handle", "()V")),
        )
        val commits = coupledCommits(
            "src/main/kotlin/com/example/api/Controller.kt",
            "src/main/kotlin/com/example/service/Service.kt",
        )

        val output = ConvergeOrchestrator.run(config(), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        val edges = (output as ConvergeOutput.Intersect).output.edges
        val edge = edges.single { setOf(it.source, it.target) == setOf(PackageName("com.example.api"), PackageName("com.example.service")) }
        assertEquals(ConvergeVerdict.ACT_NOW, edge.verdict)
        assertTrue(edge.hasCycle)
        assertTrue(edge.couplingDegree != null && edge.couplingDegree!! >= 30)
    }

    @Test
    fun `a test beside its slice that boots the app is not a package cycle`() {
        val prod = tempDir.resolve("prod").toFile().also { it.mkdirs() }
        val test = tempDir.resolve("test").toFile().also { it.mkdirs() }
        TestClassWriter.writeClassWithCalls(prod, "com/example/app/Routes", "Routes.kt", "wire", listOf(Call("com/example/api/Controller", "handle", "()V")))
        TestClassWriter.writeClassWithCalls(prod, "com/example/api/Controller", "Controller.kt", "handle", emptyList())
        TestClassWriter.writeClassWithCalls(test, "com/example/api/ControllerTest", "ControllerTest.kt", "boot", listOf(Call("com/example/app/Routes", "wire", "()V")))
        val dirs = listOf(prod to SourceSet.MAIN, test to SourceSet.TEST)

        val output = ConvergeOrchestrator.run(config(), dirs, emptyList(), projectDir, ProjectConfig.EMPTY, cacheFile, reportFile)

        assertTrue((output as ConvergeOutput.Intersect).output.edges.none { it.hasCycle }, output.output.edges.toString())
    }

    @Test
    fun `edges out of a configured composition root are not a package cycle`() {
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/api/Controller", "Controller.kt", "handle", listOf(Call("com/example/app/Helper", "help", "()V")))
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/app/Helper", "Helper.kt", "help", emptyList())
        TestClassWriter.writeClassWithCalls(classesDir, "com/example/app/Context", "Context.kt", "wire", listOf(Call("com/example/api/Controller", "handle", "()V")))
        fun cycles(project: ProjectConfig) =
            (ConvergeOrchestrator.run(config(), taggedDirs, emptyList(), projectDir, project, cacheFile, reportFile) as ConvergeOutput.Intersect).output.edges.count { it.hasCycle }

        assertEquals(1, cycles(ProjectConfig.EMPTY))
        assertEquals(0, cycles(ProjectConfig.fromJson("""{"rings":{"compositionRoots":["com.example.app.Context"]}}""")))
    }

    @Test
    fun `structural signal with no coupling yields LATENT`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/api/Controller", "Controller.kt",
            "handle", listOf(Call("com/example/service/Service", "process", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/service/Service", "Service.kt",
            "process", listOf(Call("com/example/api/Controller", "handle", "()V")),
        )

        val output = ConvergeOrchestrator.run(config(), taggedDirs, emptyList(), projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        val edges = (output as ConvergeOutput.Intersect).output.edges
        val edge = edges.single { setOf(it.source, it.target) == setOf(PackageName("com.example.api"), PackageName("com.example.service")) }
        assertEquals(ConvergeVerdict.LATENT, edge.verdict)
        assertEquals(null, edge.couplingDegree)
    }

    @Test
    fun `coupling with no structural signal yields MISSING_ABSTRACTION`() {
        // No calls between these two classes at all — clean dependency graph.
        TestClassWriter.writeClassFile(classesDir, "com/example/web/Page", "Page.kt")
        TestClassWriter.writeClassFile(classesDir, "com/example/reporting/Report", "Report.kt")
        val commits = coupledCommits(
            "src/main/kotlin/com/example/web/Page.kt",
            "src/main/kotlin/com/example/reporting/Report.kt",
        )

        val output = ConvergeOrchestrator.run(config(), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        val edges = (output as ConvergeOutput.Intersect).output.edges
        val edge = edges.single { setOf(it.source, it.target) == setOf(PackageName("com.example.web"), PackageName("com.example.reporting")) }
        assertEquals(ConvergeVerdict.MISSING_ABSTRACTION, edge.verdict)
        assertEquals(false, edge.hasCycle)
        assertEquals(false, edge.hasRingViolation)
    }

    @Test
    fun `coupling pairs that cannot be resolved to a project class are counted as unresolved`() {
        TestClassWriter.writeClassFile(classesDir, "com/example/web/Page", "Page.kt")
        val commits = coupledCommits(
            "src/main/kotlin/com/example/web/Page.kt",
            "docs/README.md",
        )

        val output = ConvergeOrchestrator.run(config(), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        assertEquals(1, (output as ConvergeOutput.Intersect).output.unresolvedCouplingPairs)
    }

    @Test
    fun `risk mode ranks by change frequency x complexity x coupling`() {
        // Foo calls Bar 3 times (fanOut=3), Bar has no outgoing calls (fanOut=0).
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/domain/Foo", "Foo.kt",
            "run",
            listOf(
                Call("com/example/domain/Bar", "a", "()V"),
                Call("com/example/domain/Bar", "b", "()V"),
                Call("com/example/domain/Bar", "c", "()V"),
            ),
        )
        TestClassWriter.writeClassFile(classesDir, "com/example/domain/Bar", "Bar.kt")

        val fooPath = "src/main/kotlin/com/example/domain/Foo.kt"
        File(projectDir, fooPath).apply { parentFile.mkdirs(); writeText("class Foo") }
        val commits = (1..6).map { i ->
            GitCommit("c$i", LocalDate.of(2024, 1, 1).plusDays(i.toLong()), "Author", listOf(FileChange(1, 0, fooPath)))
        }

        val output = ConvergeOrchestrator.run(config(mode = ConvergeMode.RISK), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        val entries = (output as ConvergeOutput.Risk).output.entries
        val fooEntry = entries.single { it.className.value == "com.example.domain.Foo" }
        assertEquals(6, fooEntry.changeFrequency)
        assertEquals(3, fooEntry.complexity)
        assertEquals(null, fooEntry.couplingDegree)
        assertEquals(6L * 3 * 1, fooEntry.riskScore)
    }

    @Test
    fun `risk mode excludes classes with no change history`() {
        TestClassWriter.writeClassFile(classesDir, "com/example/domain/Untouched", "Untouched.kt")

        val output = ConvergeOrchestrator.run(config(mode = ConvergeMode.RISK), taggedDirs, emptyList(), projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        assertTrue((output as ConvergeOutput.Risk).output.entries.isEmpty())
    }

    @Test
    fun `ring violations honour the project's rings config, agreeing with cnavRings`() {
        // Real compiler output: test-project has one default ring violation, services -> infra
        // (AuditService -> EventSender). Declaring AuditService a composition root in cnav-config.json
        // removes it. cnavRings honours that config, so cnavConverge must too — otherwise it ranks a
        // violation cnavRings says doesn't exist as ACT NOW.
        val projectTagged = listOf(File("test-project/build/classes/kotlin/main") to SourceSet.MAIN)
        val servicesInfra = setOf(PackageName("com.example.services"), PackageName("com.example.infra"))
        assertTrue(servicesInfra in convergeRingPairs(projectTagged), "fixture must produce a ring violation without config")

        File(projectDir, "cnav-config.json").writeText(
            """{"rings":{"compositionRoots":["com.example.services.AuditService"]}}""",
        )

        val converge = convergeRingPairs(projectTagged)
        assertTrue(servicesInfra !in converge)
        assertEquals(ringViolationPairs(projectTagged), converge)
    }

    @Test
    fun `a test that uses an adapter is not a ring violation`() {
        val main = File("test-project/build/classes/kotlin/main") to SourceSet.MAIN
        val test = tempDir.resolve("test").toFile().also { it.mkdirs() }
        TestClassWriter.writeClassWithCalls(test, "com/example/checks/SenderTest", "SenderTest.kt", "sends", listOf(Call("com/example/infra/EventSender", "send", "()V")))

        assertEquals(convergeRingPairs(listOf(main)), convergeRingPairs(listOf(main, test to SourceSet.TEST)))
    }

    private fun convergeRingPairs(tagged: List<Pair<File, SourceSet>>): Set<Set<PackageName>> {
        val output = ConvergeOrchestrator.run(config(), tagged, emptyList(), projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)
        return (output as ConvergeOutput.Intersect).output.edges
            .filter { it.hasRingViolation }
            .map { setOf(it.source, it.target) }
            .toSet()
    }

    private fun ringViolationPairs(tagged: List<Pair<File, SourceSet>>): Set<Set<PackageName>> {
        val analysis = RingsOrchestrator.run(
            tagged, Scope.ALL, bootstrap = false,
            plan = emptyList(), projectConfig = ProjectConfig.load(projectDir), reportFile = reportFile,
        ) as RingsAnalysis.Hexagonal
        return analysis.output.layering.violations
            .map { setOf(it.sourceClass.packageName(), it.targetClass.packageName()) }
            .filter { it.size == 2 }
            .toSet()
    }

    @Test
    fun `exclude drops edges touching the excluded package from intersect mode entirely`() {
        // di depends on (and is depended on by) two otherwise-unrelated feature packages — a
        // composition-root shape that would otherwise show up as noisy structural+coupling signal.
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/di/Wiring", "Wiring.kt",
            "configure",
            listOf(
                Call("com/example/featureA/ServiceA", "start", "()V"),
                Call("com/example/featureB/ServiceB", "start", "()V"),
            ),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/featureA/ServiceA", "ServiceA.kt",
            "start", listOf(Call("com/example/di/Wiring", "register", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/featureB/ServiceB", "ServiceB.kt",
            "start", listOf(Call("com/example/di/Wiring", "register", "()V")),
        )
        val commits = coupledCommits(
            "src/main/kotlin/com/example/di/Wiring.kt",
            "src/main/kotlin/com/example/featureA/ServiceA.kt",
        )

        val output = ConvergeOrchestrator.run(
            config(exclude = Regex("\\.di(\\.|$)")), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile,
        )

        val edges = (output as ConvergeOutput.Intersect).output.edges
        assertTrue(edges.none { it.source.value.contains(".di") || it.target.value.contains(".di") })
    }

    @Test
    fun `exclude drops matching classes from risk mode entirely`() {
        TestClassWriter.writeClassFile(classesDir, "com/example/di/Wiring", "Wiring.kt")
        val wiringPath = "src/main/kotlin/com/example/di/Wiring.kt"
        File(projectDir, wiringPath).apply { parentFile.mkdirs(); writeText("class Wiring") }
        val commits = (1..6).map { i ->
            GitCommit("c$i", LocalDate.of(2024, 1, 1).plusDays(i.toLong()), "Author", listOf(FileChange(1, 0, wiringPath)))
        }

        val output = ConvergeOrchestrator.run(
            config(mode = ConvergeMode.RISK, exclude = Regex("\\.di\\.")), taggedDirs, commits, projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile,
        )

        assertTrue((output as ConvergeOutput.Risk).output.entries.none { it.className.value.contains(".di.") })
    }

    @Test
    fun `small intersect result carries no advisory`() {
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/api/Controller", "Controller.kt",
            "handle", listOf(Call("com/example/service/Service", "process", "()V")),
        )
        TestClassWriter.writeClassWithCalls(
            classesDir, "com/example/service/Service", "Service.kt",
            "process", listOf(Call("com/example/api/Controller", "handle", "()V")),
        )

        val output = ConvergeOrchestrator.run(config(), taggedDirs, emptyList(), projectDir, ProjectConfig.load(projectDir), cacheFile, reportFile)

        assertEquals(null, (output as ConvergeOutput.Intersect).output.advisory)
    }

    @Test
    fun `advisory below threshold is null`() {
        assertEquals(null, ConvergeOrchestrator.advisoryFor(19, config()))
    }

    @Test
    fun `advisory for large all-scope result suggests both scope and exclude`() {
        val advisory = ConvergeOrchestrator.advisoryFor(40, config(exclude = null).copy(scope = Scope.ALL))

        assertTrue(advisory != null)
        assertTrue(advisory!!.contains(no.f12.codenavigator.registry.toolText("{p:scope=prod}")))
        assertTrue(advisory.contains(no.f12.codenavigator.registry.toolText("{p:exclude=}")))
        assertTrue(advisory.contains("cnav-config.json"))
    }

    @Test
    fun `advisory for large prod-scope result suggests only exclude`() {
        val advisory = ConvergeOrchestrator.advisoryFor(40, config().copy(scope = Scope.PROD, exclude = null))

        assertTrue(advisory != null)
        assertTrue(!advisory!!.contains(no.f12.codenavigator.registry.toolText("{p:scope=prod}")))
        assertTrue(advisory.contains(no.f12.codenavigator.registry.toolText("{p:exclude=}")))
    }

    @Test
    fun `advisory is null when both levers already pulled`() {
        val advisory = ConvergeOrchestrator.advisoryFor(40, config(exclude = Regex("testutil")).copy(scope = Scope.PROD))

        assertEquals(null, advisory)
    }
}
