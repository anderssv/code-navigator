package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.analysis.GitLogRunner
import no.f12.codenavigator.analysis.HotspotBuilder
import no.f12.codenavigator.analysis.HotspotConfig
import no.f12.codenavigator.analysis.HotspotFormatter

import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Produces console output only")
abstract class HotspotTask : CodeNavigatorTask() {

    @Option(option = "after", description = "Only consider commits after this date")
    @get:Internal
    var after: String? = null

    @Option(option = "min-revs", description = "Min revisions to include")
    @get:Internal
    var minRevs: String? = null

    @Option(option = "top", description = "Max results")
    @get:Internal
    var top: String? = null

    @Option(option = "no-follow", description = "Disable git rename tracking")
    @get:Internal
    var noFollow: Boolean = false

    @Option(option = "scope", description = "Filter by source set: all, prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        after?.let { put("after", it) }
        minRevs?.let { put("min-revs", it) }
        top?.let { put("top", it) }
        if (noFollow) put("no-follow", "true")
    }

    @TaskAction
    fun showHotspots() {
        val config = HotspotConfig.parse(
            TaskRegistry.HOTSPOTS.enhanceProperties(buildOptionsMap()),
        )

        val commits = GitLogRunner.run(project.projectDir, config.after, followRenames = config.followRenames, scope = config.scope, sourceRoots = project.historySourceRoots())
        val hotspots = HotspotBuilder.build(commits, config.minRevs, config.top, projectDir = project.projectDir)

        if (hotspots.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "No hotspots found."))
            return
        }

        logger.quiet(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> HotspotFormatter.format(hotspots)
        OutputFormat.JSON -> HotspotFormatter.formatJson(hotspots)
        OutputFormat.LLM -> HotspotFormatter.formatLlm(hotspots)
    }
})
    }
}
