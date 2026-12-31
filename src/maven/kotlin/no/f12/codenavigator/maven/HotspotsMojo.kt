package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.analysis.GitLogRunner
import no.f12.codenavigator.analysis.HotspotBuilder
import no.f12.codenavigator.analysis.HotspotConfig
import no.f12.codenavigator.analysis.HotspotFormatter
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject

@Mojo(name = "hotspots")
class HotspotsMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "after")
    private var after: String? = null

    @Parameter(property = "min-revs")
    private var minRevs: String? = null

    @Parameter(property = "top")
    private var top: String? = null

    @Parameter(property = "no-follow")
    private var noFollow: Boolean = false

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        val config = HotspotConfig.parse(TaskRegistry.HOTSPOTS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.HOTSPOTS, buildPropertyMap())))

        val commits = GitLogRunner.run(project.basedir, config.after, followRenames = config.followRenames, scope = config.scope, sourceRoots = project.historySourceRoots())
        val hotspots = HotspotBuilder.build(commits, config.minRevs, config.top, projectDir = project.basedir)

        if (hotspots.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No hotspots found."))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> HotspotFormatter.format(hotspots)
        OutputFormat.JSON -> HotspotFormatter.formatJson(hotspots)
        OutputFormat.LLM -> HotspotFormatter.formatLlm(hotspots)
    }
})
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        format?.let { put("format", it) }
        after?.let { put("after", it) }
        minRevs?.let { put("min-revs", it) }
        top?.let { put("top", it) }
        if (noFollow) put("no-follow", null)
    }
}
