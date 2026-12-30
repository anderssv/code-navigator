package no.f12.codenavigator.navigation.report

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.analysis.GitCommit
import no.f12.codenavigator.analysis.HotspotBuilder
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.classinfo.ClassScanner
import no.f12.codenavigator.navigation.deadcode.DeadCode
import no.f12.codenavigator.navigation.deadcode.DeadCodeOrchestrator
import no.f12.codenavigator.navigation.dsm.CohesionOrchestrator
import no.f12.codenavigator.navigation.dsm.CohesionResult
import no.f12.codenavigator.navigation.dsm.CycleDetail
import no.f12.codenavigator.navigation.dsm.MoveSuggestOrchestrator
import no.f12.codenavigator.navigation.dsm.MoveSuggestionResult
import no.f12.codenavigator.navigation.dsm.PackageDependencyBuilder
import no.f12.codenavigator.navigation.dsm.HexRingsOutput
import no.f12.codenavigator.navigation.dsm.RingsConfig
import no.f12.codenavigator.navigation.dsm.RingsOrchestrator
import no.f12.codenavigator.navigation.metrics.MetricsBuilder
import no.f12.codenavigator.navigation.metrics.MetricsResult
import no.f12.codenavigator.navigation.rank.TypeRanker
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.navigation.dsm.CyclesConfig
import no.f12.codenavigator.navigation.dsm.CyclesOrchestrator
import no.f12.codenavigator.config.OutputFormat
import java.io.File

/** Typed result of the composite report, holding each sub-analysis's domain object so a formatter can render TEXT, JSON, or LLM from the same data rather than re-parsing rendered markdown. */
data class ReportData(
    val metrics: MetricsResult,
    val cycles: List<CycleDetail>,
    val displayPrefix: PackageName,
    val compositionRootsLeftOut: Int = 0,
    val rings: HexRingsOutput,
    /** Null when there are no move suggestions (result absent or empty). */
    val moveSuggestions: MoveSuggestionResult?,
    /** Null when cohesion couldn't be computed (e.g. too few packages). */
    val cohesion: CohesionResult?,
    val deadCode: List<DeadCode>,
    val topN: Int,
    val scope: Scope,
    val skippedFileWarning: String?,
)

/**
 * Shared by ReportTask (Gradle) and ReportMojo (Maven) so both build tools run the exact same
 * composite pipeline. Test class directories and git commits are resolved by each build tool and
 * passed in (they differ per tool / are I/O), keeping the aggregation logic build-tool-neutral.
 */
object ReportOrchestrator {

    fun run(
        config: ReportConfig,
        classDirectories: List<File>,
        testClassDirectories: List<File>,
        commits: List<GitCommit>,
        cacheDir: File,
        reportFile: File,
        projectConfig: ProjectConfig,
        taggedDirs: List<Pair<File, SourceSet>>? = null,
    ): ReportData {
        // Scope-specific cache file: `classDirectories` is already narrowed by config.scope, and
        // CacheFreshness only compares timestamps — sharing one file with the full-project tasks
        // would let a --scope=prod report read back a graph that still holds the test classes.
        val graphResult = CallGraphCache.getOrBuild(CallGraphCache.cacheFileFor(cacheDir, config.scope), classDirectories)
        val skippedFileWarning = SkippedFileReporter.report(graphResult.skippedFiles, reportFile)
        val graph = graphResult.data

        val classResult = ClassScanner.scan(classDirectories)
        val rankedTypes = TypeRanker.rank(graph, projectOnly = true, collapseLambdas = true)

        val testGraph = if (testClassDirectories.isNotEmpty()) {
            CallGraphCache.getOrBuild(File(cacheDir, no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache.TEST_FILE_NAME), testClassDirectories).data
        } else {
            null
        }

        val deadCode = DeadCodeOrchestrator.findDeadCode(
            DeadCodeOrchestrator.DeadCodeInput(
                graph = graph,
                classDirectories = classDirectories,
                testGraph = testGraph,
                excludeAnnotated = config.deadCode.excludeAnnotated.toSet(),
                modifierAnnotated = config.deadCode.modifierAnnotated.toSet(),
                supertypeEntryPoints = config.deadCode.supertypeEntryPoints,
                receiverTypeEntryPoints = config.deadCode.receiverTypeEntryPoints,
                scope = config.deadCode.scope,
                cacheDir = cacheDir,
            ),
        )

        val projectClasses = scanProjectClasses(classDirectories)
        // The same analysis as the cycles task: production and test code apart, composition roots from the project config.
        val cyclesOutput = CyclesOrchestrator.run(
            CyclesConfig(PackageName(""), config.packageFilter, false, 2, if (taggedDirs == null) Scope.ALL else config.scope, OutputFormat.TEXT, false, 0),
            taggedDirs ?: classDirectories.map { it to SourceSet.MAIN },
            emptyList(),
            File(reportFile.parentFile, "skipped-cycles.txt"),
            projectConfig = projectConfig,
        )
        val displayPrefix = cyclesOutput.displayPrefix
        val cycleDetails = cyclesOutput.details

        val hotspots = HotspotBuilder.build(commits, minRevs = 1, top = config.top)

        val metrics = MetricsBuilder.build(
            classes = classResult.data,
            rankedTypes = rankedTypes,
            cyclicPairCount = cycleDetails.size,
            deadCode = deadCode,
            hotspots = hotspots,
        )

        val ringResult = RingsOrchestrator.analyse(
            classDirectories = classDirectories,
            projectClasses = projectClasses,
            taggedDirs = emptyList(),
            scope = config.scope,
            plan = emptyList(),
            config = projectConfig.rings,
            reportFile = reportFile,
            modulesOfClass = emptyMap(),
        )

        val moveOutput = MoveSuggestOrchestrator.run(config.moveSuggest, classDirectories, reportFile)
        val moveSuggestions = moveOutput.result?.takeIf { it.suggestions.isNotEmpty() }

        val cohesionOutput = CohesionOrchestrator.run(config.cohesion, classDirectories, reportFile)

        return ReportData(
            metrics = metrics,
            cycles = cycleDetails,
            displayPrefix = displayPrefix,
            compositionRootsLeftOut = cyclesOutput.compositionRootsLeftOut,
            rings = ringResult,
            moveSuggestions = moveSuggestions,
            cohesion = cohesionOutput.result,
            deadCode = deadCode,
            topN = config.top,
            scope = config.scope,
            skippedFileWarning = skippedFileWarning,
        )
    }
}
