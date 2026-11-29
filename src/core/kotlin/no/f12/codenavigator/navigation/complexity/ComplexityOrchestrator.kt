package no.f12.codenavigator.navigation.complexity

import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.bytecode.LambdaCollapser
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** [results] in scope (all of them, for run history); [shown] the top ones. */
data class ComplexityOutput(val results: List<ClassComplexity>, val shown: List<ClassComplexity>, val skippedFileWarning: String?)

/** Shared by ComplexityTask (Gradle) and ComplexityMojo (Maven). */
object ComplexityOrchestrator {

    fun run(config: ComplexityConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File): ComplexityOutput {
        // The graph from the scoped source sets only: with every source set, test callers count towards fan-in.
        val scoped = taggedDirs.filter { config.scope.matchesSourceSet(it.second) }
        val graphResult = CallGraphCache.getOrBuildTagged(CallGraphCache.cacheFileFor(cacheDir, config.scope), scoped)
        val warning = SkippedFileReporter.report(graphResult.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val raw = ClassComplexityAnalyzer.analyze(graph = graphResult.data, classPattern = config.classPattern, projectOnly = config.projectOnly)
        val results = if (config.collapseLambdas) LambdaCollapser.collapseComplexity(raw) else raw
        return ComplexityOutput(results, results.take(config.top), warning)
    }
}
