package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.effects.EffectsConfig
import no.f12.codenavigator.navigation.effects.EffectsFormatter
import no.f12.codenavigator.navigation.effects.EffectsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "effects")
class EffectsMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "pattern")
    private var pattern: String? = null

    @Parameter(property = "file")
    private var file: String? = null

    @Parameter(property = "line")
    private var line: String? = null

    @Parameter(property = "changed-since")
    private var changedSince: String? = null

    @Parameter(property = "maxdepth")
    private var maxdepth: String? = null

    @Parameter(property = "include-reads")
    private var includeReads: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            EffectsConfig.parse(TaskRegistry.EFFECTS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.EFFECTS, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "effects failed: ${e.message}", TaskRegistry.EFFECTS.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }
        val output = EffectsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.build.directory, "cnav"), project.basedir, project.projectConfig(),
            BranchScan(project.allSourceRoots(), BranchScanner::scan),
        )
        output.skippedFileWarning?.let { log.warn(it) }
        if (output.results.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No method found for '${output.target}'.", output.notes.ifEmpty { listOf("Use Class.method (OrderService.approve); the class must be compiled.") }))
            return
        }
        println(OutputWrapper.formatAndWrap(config.format) { EffectsFormatter.output(output, it) })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        changedSince?.let { put("changed-since", it) }
        maxdepth?.let { put("maxdepth", it) }
        includeReads?.let { put("include-reads", it) }
        scope?.let { put("scope", it) }
    }
}
