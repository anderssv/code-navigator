package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.bytecode.RootPackageDetector
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.bytecode.SourceSetResolver
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.bytecode.modulesOfClass
import no.f12.codenavigator.navigation.types.AnalysisWorkspace
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

data class CyclesOutput(
    val details: List<CycleDetail>,
    val displayPrefix: PackageName,
    val testInvolvement: TestInvolvement.Counts?,
    val skippedFileWarning: String?,
    val moduleLabels: Map<PackageName, Set<String>> = emptyMap(),
    val compositionRootsLeftOut: Int = 0,
)

/** Shared by CyclesTask (Gradle) and CyclesMojo (Maven) so both build tools run the exact same pipeline. */
object CyclesOrchestrator {

    fun run(
        config: CyclesConfig,
        workspace: AnalysisWorkspace,
        plan: List<PlanStep>,
        reportFile: File,
        projectConfig: ProjectConfig,
    ): CyclesOutput = run(
        config,
        workspace.taggedClassDirectories(),
        plan,
        reportFile,
        projectConfig,
        workspace.modulesOfClass(),
    )

    fun run(
        config: CyclesConfig,
        taggedDirs: List<Pair<File, SourceSet>>,
        plan: List<PlanStep>,
        reportFile: File,
        projectConfig: ProjectConfig,
        modulesOfClass: Map<ClassName, Set<String>> = emptyMap(),
    ): CyclesOutput {
        val classDirectories = taggedDirs.filter { config.scope.matchesSourceSet(it.second) }.map { it.first }
        val projectClasses = scanProjectClasses(classDirectories)
        val displayPrefix = RootPackageDetector.detectFromClassNames(projectClasses.toList())

        // Production never depends on test code, so no cycle can mix them. Merged into one node per package, a test
        // beside its slice that boots the app would look like a loop through the root.
        val compositionRootPatterns = projectConfig.rings.compositionRoots
        val sourceSets = taggedDirs.map { it.second }.toSet()
        if (config.scope == Scope.ALL && SourceSet.MAIN in sourceSets && SourceSet.TEST in sourceSets) {
            val parts = listOf(Scope.PROD, Scope.TEST).map { scope -> analyse(config.copy(scope = scope), taggedDirs, plan, reportFile, modulesOfClass, displayPrefix, compositionRootPatterns) }
            val details = parts.flatMap { it.details }
            val resolver = SourceSetResolver.from(taggedDirs)
            val testInvolvement = if (details.isEmpty()) null else TestInvolvement.count(details.flatMap { it.edges }.flatMap { it.classEdges }) { resolver.sourceSetOf(it) }
            return CyclesOutput(details, displayPrefix, testInvolvement, parts.mapNotNull { it.skippedFileWarning }.firstOrNull(), parts.map { it.moduleLabels }.fold(emptyMap()) { acc, m -> acc + m }, parts.sumOf { it.compositionRootsLeftOut })
        }
        return analyse(config, taggedDirs, plan, reportFile, modulesOfClass, displayPrefix, compositionRootPatterns)
    }

    private fun analyse(
        config: CyclesConfig,
        taggedDirs: List<Pair<File, SourceSet>>,
        plan: List<PlanStep>,
        reportFile: File,
        modulesOfClass: Map<ClassName, Set<String>>,
        displayPrefix: PackageName,
        compositionRootPatterns: List<String>,
    ): CyclesOutput {
        val classDirectories = taggedDirs.filter { config.scope.matchesSourceSet(it.second) }.map { it.first }
        val projectClasses = scanProjectClasses(classDirectories)

        val result = DsmDependencyExtractor.extract(classDirectories, projectClasses, config.packageFilter, config.includeExternal, filterTargets = true)
        val skippedFileWarning = SkippedFileReporter.report(result.skippedFiles, reportFile)
        // Edges out of a composition root close a loop only because it wires everything by design.
        val (fromRoots, wired) = result.data.partition { dep -> compositionRootPatterns.any { RingsConfig.matchesGlob(dep.sourceClass.value, it) } }
        val dependencies = PlanMutator.apply(wired, plan)

        val matrix = DsmMatrixBuilder.build(dependencies, displayPrefix, config.depth)

        val adjacency = CycleDetector.adjacencyMapFrom(matrix)
        val cycles = CycleDetector.findCycles(adjacency)
        val details = CycleDetector.enrich(cycles, matrix)
        val moduleLabels = ModulePackageLabels.build(projectClasses, modulesOfClass, displayPrefix, config.depth)

        val testInvolvement = if (details.isNotEmpty() && config.scope == Scope.ALL) {
            val resolver = SourceSetResolver.from(taggedDirs)
            val classEdges = details.flatMap { it.edges }.flatMap { it.classEdges }
            TestInvolvement.count(classEdges) { resolver.sourceSetOf(it) }
        } else {
            null
        }

        return CyclesOutput(details, displayPrefix, testInvolvement, skippedFileWarning, moduleLabels, fromRoots.map { it.sourceClass }.toSet().size)
    }
}
