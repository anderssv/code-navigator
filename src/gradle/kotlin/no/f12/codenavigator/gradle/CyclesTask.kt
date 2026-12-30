package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.history.RunMetrics
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.dsm.CyclesConfig
import no.f12.codenavigator.navigation.dsm.CyclesFormatter
import no.f12.codenavigator.navigation.dsm.CyclesOrchestrator
import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class CyclesTask : WorkspaceAnalysisTask() {

    @Option(option = "package-filter", description = "Only include packages under this prefix")
    @get:Internal
    var packageFilter: String? = null

    @Option(option = "include-external", description = "Include dependencies on classes outside the project")
    @get:Internal
    var includeExternal: String? = null

    @Option(option = "dsm-depth", description = "Package grouping depth")
    @get:Internal
    var dsmDepth: String? = null

    @Option(option = "root-package", description = "Deprecated: use package-filter instead. Only include packages under this prefix")
    @get:Internal
    var rootPackage: String? = null

    @Option(option = "scope", description = "Filter by source set: all, prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    @Option(option = "fail-on-violation", description = "Fail the build when cycle count exceeds --max-cycles (--no-fail-on-violation switches it back off)")
    @get:Internal
    var failOnViolation: Boolean? = null

    @Option(option = "max-cycles", description = "Max allowed cycles before failing the build (used with --fail-on-violation)")
    @get:Internal
    var maxCycles: String? = null

    @Option(option = "no-compare", description = "Don't compare with, or overwrite, the previous run's stored result")
    @get:Internal
    var noCompare: Boolean? = null

    @Option(option = "compare-with", description = "Compare with an older run: a run count (3) or an age (12h, 7d, 2w)")
    @get:Internal
    var compareWith: String? = null

    @Option(option = "trend", description = "Also show the trend over windows of this size (e.g. 7d)")
    @get:Internal
    var trend: String? = null

    override fun analysisOptionsMap(): Map<String, String?> = buildMap {
        packageFilter?.let { put("package-filter", it) }
        includeExternal?.let { put("include-external", it) }
        dsmDepth?.let { put("dsm-depth", it) }
        rootPackage?.let { put("root-package", it) }
        scope?.let { put("scope", it) }
        noCompare?.let { put("no-compare", "true") }
        compareWith?.let { put("compare-with", it) }
        trend?.let { put("trend", it) }
        failOnViolation?.let { put("fail-on-violation", it.toString()) }
        maxCycles?.let { put("max-cycles", it) }
    }

    @TaskAction
    fun showCycles() {
        val extension = project.codeNavigatorExtension()
        val cliProps = TaskRegistry.CYCLE_DETECTION.enhanceProperties(buildOptionsMap())
        val props = extension.resolveProperties(cliProps)

        val config = CyclesConfig.parse(props)
        config.deprecations().forEach { logger.warn(it) }

        val workspace = resolveAnalysisWorkspace()
        val reportFile = File(project.layout.buildDirectory.asFile.get(), "cnav/skipped-files.txt")
        val output = CyclesOrchestrator.run(config, workspace, loadPlanSteps(), reportFile, projectConfig)

        output.skippedFileWarning?.let { logger.warn(it) }

        if (output.details.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, CyclesFormatter.emptyMessage(output.compositionRootsLeftOut)))
            reportComparison("cycles", props, RunMetrics.cycles(output.details), config.format)
            return
        }

        logger.quiet(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> CyclesFormatter.format(output.details, displayPrefix = output.displayPrefix, testInvolvement = output.testInvolvement, moduleLabels = output.moduleLabels, compositionRootsLeftOut = output.compositionRootsLeftOut)
        OutputFormat.JSON -> CyclesFormatter.formatJson(output.details, displayPrefix = output.displayPrefix, testInvolvement = output.testInvolvement, moduleLabels = output.moduleLabels, compositionRootsLeftOut = output.compositionRootsLeftOut)
        OutputFormat.LLM -> CyclesFormatter.formatLlm(output.details, displayPrefix = output.displayPrefix, testInvolvement = output.testInvolvement, moduleLabels = output.moduleLabels, compositionRootsLeftOut = output.compositionRootsLeftOut)
    }
})
        reportComparison("cycles", props, RunMetrics.cycles(output.details), config.format)

        if (config.failOnViolation && output.details.size > config.maxCycles) {
            throw GradleException("cnavCycles found ${output.details.size} cycle(s), exceeding --max-cycles=${config.maxCycles}")
        }
    }
}
