package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.refactor.ChangeSignatureConfig
import no.f12.codenavigator.navigation.refactor.ChangeSignatureFormatter
import no.f12.codenavigator.navigation.refactor.ChangeSignatureRewriter
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.plugins.annotations.ResolutionScope
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "change-signature", requiresDependencyResolution = ResolutionScope.TEST)
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class ChangeSignatureMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "pattern")
    private var pattern: String? = null

    @Parameter(property = "target-class")
    private var targetClass: String? = null

    @Parameter(property = "method")
    private var method: String? = null

    @Parameter(property = "params")
    private var params: String? = null

    @Parameter(property = "defaults")
    private var defaults: String? = null

    @Parameter(property = "preview")
    private var preview: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            ChangeSignatureConfig.parse(
                TaskRegistry.CHANGE_SIGNATURE_TASK.enhanceProperties(project.applyConfigDefaults(TaskRegistry.CHANGE_SIGNATURE_TASK, buildPropertyMap())),
                project.allSourceRoots(),
            )
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "change-signature failed: ${e.message}",
                TaskRegistry.CHANGE_SIGNATURE_TASK.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }

        val result = ChangeSignatureRewriter.change(
            sourceRoots = project.allSourceRoots(),
            classDirectories = listOf(File(project.build.outputDirectory), File(project.build.testOutputDirectory)).filter { it.exists() },
            className = config.className,
            methodName = config.methodName,
            newParams = config.params,
            defaults = config.parsedDefaults(),
            preview = config.preview,
            dependencyClasspath = project.testClasspathElements.map { File(it.toString()).toPath() },
        )

        if (result.changes.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, result.reason ?: "No changes needed.", emptyList()))
            if (result.reason != null) throw MojoFailureException("code-navigator: the task failed; see the output above.")
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
            when (format) {
                OutputFormat.TEXT, OutputFormat.DIFF -> ChangeSignatureFormatter.format(result, config)
                OutputFormat.JSON -> ChangeSignatureFormatter.format(result, config.copy(format = OutputFormat.JSON))
                OutputFormat.LLM -> ChangeSignatureFormatter.format(result, config.copy(format = OutputFormat.LLM))
            }
        })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        pattern?.let { put("pattern", it) }
        targetClass?.let { put("target-class", it) }
        method?.let { put("method", it) }
        params?.let { put("params", it) }
        defaults?.let { put("defaults", it) }
        preview?.let { put("preview", it) }
    }
}
