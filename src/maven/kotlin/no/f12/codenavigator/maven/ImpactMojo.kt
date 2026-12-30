package no.f12.codenavigator.maven

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.impact.ChangeImpactConfig
import no.f12.codenavigator.navigation.impact.ChangeImpactFormatter
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "impact")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class ImpactMojo : AbstractMojo() {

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

    @Parameter(property = "depth")
    private var depth: String? = null

    @Parameter(property = "verbose")
    private var verbose: String? = null

    @Parameter(property = "only")
    private var only: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            ChangeImpactConfig.parse(TaskRegistry.IMPACT.enhanceProperties(project.applyConfigDefaults(TaskRegistry.IMPACT, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            throw MojoFailureException("${e.message}\n" + TaskRegistry.IMPACT.renderExamples(BuildTool.MAVEN).joinToString("\n"))
        }
        val output = ChangeImpactOrchestrator.run(config, project.taggedClassDirectories(), File(project.build.directory, "cnav"), project.projectConfig(), project.basedir)
        output.skippedFileWarning?.let { log.warn(it) }
        val impact = output.impact
        if (impact == null) {
            println(OutputWrapper.emptyResult(config.format, if (output.notes.isNotEmpty()) "Nothing to analyse at '${output.target}'." else "No class or method found for '${output.target}'.", output.notes.ifEmpty { listOf("Use the class name (Person) or Class.method (Person.actionsOn); the class must be compiled.") }))
            return
        }
        if (config.only != null) {
            println(ChangeImpactFormatter.format(impact, config.format, only = config.only))
            return
        }
        println(OutputWrapper.formatAndWrap(config.format) { ChangeImpactFormatter.format(impact, it, config.verbose, notes = output.notes) })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        depth?.let { put("depth", it) }
        changedSince?.let { put("changed-since", it) }
        scope?.let { put("scope", it) }
        only?.let { put("only", it) }
        verbose?.let { put("verbose", it) }
    }
}
