package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.bytecode.RootPackageDetector
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** The whole simulate-move task after option parsing, the same for both build tools: the output to print. */
object SimulateMoveOrchestrator {

    /** [type] as given (FQN or simple name), not pattern-enhanced; [plan] steps are applied first. */
    fun output(config: SimulateMoveConfig, type: String, taggedDirs: List<Pair<File, SourceSet>>, plan: List<PlanStep>, reportFile: File): String {
        val classDirectories = taggedDirs.filter { config.scope.matchesSourceSet(it.second) }.map { it.first }
        val projectClasses = scanProjectClasses(classDirectories)
        val matches = if (ClassName(type) in projectClasses) listOf(ClassName(type)) else projectClasses.filter { it.simpleName() == type }.sortedBy { it.value }
        if (matches.size != 1) {
            val message = if (matches.isEmpty()) "Class '$type' not found in project." else "Class name '$type' is ambiguous: ${matches.joinToString(", ")}. Give the full name."
            return OutputWrapper.emptyResult(config.format, message)
        }

        // Edges inside a package too: moving one end of such an edge makes it cross packages, which is how a move
        // creates a cycle.
        val extracted = DsmDependencyExtractor.extract(classDirectories, projectClasses, config.packageFilter, includeExternal = false, filterTargets = true, includeSamePackage = true)
        val warning = SkippedFileReporter.report(extracted.skippedFiles, reportFile)
        val dependencies = PlanMutator.apply(extracted.data, plan, dropSamePackageEdges = false)
        val root = RootPackageDetector.detectFromClassNames(projectClasses.toList())
        val result = SimulateMoveAnalyzer.analyze(dependencies, matches.single(), config.toPackage, root, config.depth)

        val output = OutputWrapper.formatAndWrap(config.format) { format ->
            when (format) {
                OutputFormat.TEXT, OutputFormat.DIFF -> SimulateMoveFormatter.formatText(result)
                OutputFormat.JSON -> SimulateMoveFormatter.formatJson(result)
                OutputFormat.LLM -> SimulateMoveFormatter.formatLlm(result)
            }
        }
        return listOfNotNull(warning, output).joinToString("\n")
    }
}
