package no.f12.codenavigator.gradle

import no.f12.codenavigator.history.RunMetrics
import no.f12.codenavigator.formatting.DsmOutputFormatter
import no.f12.codenavigator.navigation.dsm.BalanceConfig
import no.f12.codenavigator.navigation.dsm.BalanceOrchestrator
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class BalanceTask : WorkspaceAnalysisTask() {

    @Option(option = "package-filter", description = "Only include packages under this prefix")
    @get:Internal
    var packageFilter: String? = null

    @Option(option = "include-external", description = "Include dependencies on classes outside the project")
    @get:Internal
    var includeExternal: String? = null

    @Option(option = "dsm-depth", description = "Package grouping depth")
    @get:Internal
    var dsmDepth: String? = null

    @Option(option = "top", description = "Max results")
    @get:Internal
    var top: String? = null

    @Option(option = "after", description = "Only consider commits after this date")
    @get:Internal
    var after: String? = null

    @Option(option = "min-revs", description = "Min revisions to include")
    @get:Internal
    var minRevs: String? = null

    @Option(option = "no-follow", description = "Disable git rename tracking")
    @get:Internal
    var noFollow: Boolean = false

    @Option(option = "scope", description = "Filter by source set: all, prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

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
        noCompare?.let { put("no-compare", "true") }
        compareWith?.let { put("compare-with", it) }
        trend?.let { put("trend", it) }
        packageFilter?.let { put("package-filter", it) }
        includeExternal?.let { put("include-external", it) }
        dsmDepth?.let { put("dsm-depth", it) }
        top?.let { put("top", it) }
        after?.let { put("after", it) }
        minRevs?.let { put("min-revs", it) }
        if (noFollow) put("no-follow", "true")
        scope?.let { put("scope", it) }
    }

    @TaskAction
    fun showBalance() {
        val extension = project.codeNavigatorExtension()
        val cliProps = TaskRegistry.BALANCE.enhanceProperties(buildOptionsMap())
        val props = extension.resolveProperties(cliProps)

        val config = BalanceConfig.parse(props)

        val workspace = resolveAnalysisWorkspace()
        val classDirectories = workspace.classDirectories(config.scope)

        val reportFile = File(project.layout.buildDirectory.asFile.get(), "cnav/skipped-files.txt")
        val output = BalanceOrchestrator.run(config, classDirectories, reportFile, project.projectDir, projectConfig, project.historySourceRoots())

        output.skippedFileWarning?.let { logger.warn(it) }
        DsmOutputFormatter.format(output, config.format)?.let { logger.quiet(it) }
        reportComparison("balance", props, RunMetrics.balance(output.result), config.format)
    }
}
