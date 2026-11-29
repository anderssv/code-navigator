package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import org.apache.maven.plugin.MojoFailureException

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.refactor.RenamePropertyConfig
import no.f12.codenavigator.navigation.refactor.RenamePropertyFormatter
import no.f12.codenavigator.navigation.refactor.RenamePropertyRewriter
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.ResolutionScope
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "rename-property", requiresDependencyResolution = ResolutionScope.TEST)
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class RenamePropertyMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "target-class")
    private var targetClass: String? = null

    @Parameter(property = "property")
    private var property: String? = null

    @Parameter(property = "new-name")
    private var newName: String? = null

    @Parameter(property = "preview")
    private var preview: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            RenamePropertyConfig.parse(TaskRegistry.RENAME_PROPERTY_TASK.enhanceProperties(project.applyConfigDefaults(TaskRegistry.RENAME_PROPERTY_TASK, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "rename-property failed: ${e.message}",
                TaskRegistry.RENAME_PROPERTY_TASK.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }

        val sourceRoots = project.allSourceRoots()

        val result = RenamePropertyRewriter.rename(
            sourceRoots = sourceRoots,
            className = config.className,
            propertyName = config.propertyName,
            newName = config.newName,
            preview = config.preview,
            classesRoots = listOf(File(project.build.outputDirectory), File(project.build.testOutputDirectory)).filter { it.exists() },
            dependencyClasspath = project.testClasspathElements.map { File(it.toString()).toPath() },
        )

        if (result.changes.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No changes needed.", noResultsHints(config)))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> RenamePropertyFormatter.format(result, config)
        OutputFormat.JSON -> RenamePropertyFormatter.format(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.JSON))
        OutputFormat.LLM -> RenamePropertyFormatter.format(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.LLM))
    }
})
    }

    private fun noResultsHints(config: RenamePropertyConfig): List<String> = buildList {
        add("Ensure the class name is fully qualified (e.g., com.example.MyClass).")
        add("Check that the property '${config.propertyName}' exists in '${config.className}'.")
        add("Only Kotlin source files (.kt) are searched.")
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        targetClass?.let { put("target-class", it) }
        property?.let { put("property", it) }
        newName?.let { put("new-name", it) }
        preview?.let { put("preview", it) }
    }
}
