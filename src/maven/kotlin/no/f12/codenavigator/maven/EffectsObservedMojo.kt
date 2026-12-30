package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.effects.ObservedEffectsConfig
import no.f12.codenavigator.navigation.effects.ObservedEffectsFormatter
import no.f12.codenavigator.navigation.effects.ObservedEffectsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "effects-observed")
class EffectsObservedMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "spans")
    private var spans: String? = null

    @Parameter(property = "coverage")
    private var coverage: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val task = TaskRegistry.EFFECTS_OBSERVED
        val output = try {
            val config = ObservedEffectsConfig.parse(task.enhanceProperties(project.applyConfigDefaults(task, buildPropertyMap())))
            config to ObservedEffectsOrchestrator.run(config, project.taggedClassDirectories(), File(project.build.directory, "cnav"), project.basedir, project.projectConfig())
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "effects-observed failed: ${e.message}", task.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }
        println(OutputWrapper.formatAndWrap(output.first.format) { ObservedEffectsFormatter.format(output.second, it) })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        spans?.let { put("spans", it) }
        coverage?.let { put("coverage", it) }
        scope?.let { put("scope", it) }
    }
}
