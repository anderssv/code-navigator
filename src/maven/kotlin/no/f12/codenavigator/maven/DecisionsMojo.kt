package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchScanner
import no.f12.codenavigator.navigation.decisions.DecisionsConfig
import no.f12.codenavigator.navigation.decisions.DecisionsFormatter
import no.f12.codenavigator.navigation.decisions.DecisionsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "decisions")
class DecisionsMojo : AbstractMojo() {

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

    @Parameter(property = "maxdepth")
    private var maxdepth: String? = null

    @Parameter(property = "only")
    private var only: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            DecisionsConfig.parse(TaskRegistry.DECISIONS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.DECISIONS, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "decisions failed: ${e.message}", TaskRegistry.DECISIONS.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }
        val output = DecisionsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.build.directory, "cnav"), project.basedir, project.projectConfig(),
            BranchScan(project.allSourceRoots(), BranchScanner::scan),
        )
        output.skippedFileWarning?.let { log.warn(it) }
        if (output.trees.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No method found for '${output.target}'.", output.notes.ifEmpty { listOf("Use Class.method (OrderController.submit); the class must be compiled.") }))
            return
        }
        println(OutputWrapper.formatAndWrap(config.format) { DecisionsFormatter.output(output, it) })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        maxdepth?.let { put("maxdepth", it) }
        only?.let { put("only", it) }
    }
}
