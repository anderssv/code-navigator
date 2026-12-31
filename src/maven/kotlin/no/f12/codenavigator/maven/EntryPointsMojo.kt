package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.entrypoints.EntryPointsConfig
import no.f12.codenavigator.navigation.entrypoints.EntryPointsFormatter
import no.f12.codenavigator.navigation.entrypoints.EntryPointsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "entry-points")
class EntryPointsMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "pattern")
    private var pattern: String? = null

    @Parameter(property = "maxdepth")
    private var maxdepth: String? = null

    @Parameter(property = "all")
    private var all: String? = null

    @Parameter(property = "top")
    private var top: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            EntryPointsConfig.parse(TaskRegistry.ENTRY_POINTS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.ENTRY_POINTS, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "entry-points failed: ${e.message}", TaskRegistry.ENTRY_POINTS.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }
        val output = EntryPointsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.build.directory, "cnav"), project.basedir, project.projectConfig(),
            BranchScan(project.allSourceRoots(), BranchScanner::scan),
        )
        output.skippedFileWarning?.let { log.warn(it) }
        println(OutputWrapper.formatAndWrap(config.format) { EntryPointsFormatter.output(output, it) })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        maxdepth?.let { put("maxdepth", it) }
        all?.let { put("all", it) }
        top?.let { put("top", it) }
        scope?.let { put("scope", it) }
    }
}
