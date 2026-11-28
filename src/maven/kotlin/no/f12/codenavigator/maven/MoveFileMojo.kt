package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import org.apache.maven.plugin.MojoFailureException

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.refactor.MoveClassFormatter
import no.f12.codenavigator.navigation.refactor.MoveFileConfig
import no.f12.codenavigator.navigation.refactor.MoveFileRewriter
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "move-file")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class MoveFileMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "from-file")
    private var fromFile: String? = null

    @Parameter(property = "to-package")
    private var toPackage: String? = null

    @Parameter(property = "move-tests")
    private var moveTests: String? = null

    @Parameter(property = "preview")
    private var preview: String? = null

    override fun execute() {
        project.checkStaleness(log)
        val config = try {
            MoveFileConfig.parse(TaskRegistry.MOVE_FILE_TASK.enhanceProperties(project.applyConfigDefaults(TaskRegistry.MOVE_FILE_TASK, buildPropertyMap())))
        } catch (e: IllegalArgumentException) {
            println(OutputWrapper.emptyResult(OutputFormat.LLM, "move-file failed: ${e.message}",
                TaskRegistry.MOVE_FILE_TASK.renderExamples(BuildTool.MAVEN)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }

        val sourceRoots = project.allSourceRoots()

        val classpath = listOfNotNull(
            File(project.build.outputDirectory).takeIf { it.exists() }?.toPath(),
            File(project.build.testOutputDirectory).takeIf { it.exists() }?.toPath(),
        )

        val result = try {
            MoveFileRewriter.move(
                sourceRoots = sourceRoots,
                fromFile = config.fromFile,
                toPackage = config.toPackage,
                classpath = classpath,
                preview = config.preview,
                moveTests = config.moveTests,
            ).let { r -> r.copy(warnings = r.warnings.map { no.f12.codenavigator.registry.DocTemplate.render(it, BuildTool.MAVEN) }) }
        } catch (e: Exception) {
            println(OutputWrapper.emptyResult(config.format, "move-file failed: ${e.message ?: "unknown error"}", noResultsHints(config)))
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }

        if (result.error != null) {
            println(OutputWrapper.formatAndWrap(config.format) { no.f12.codenavigator.registry.DocTemplate.render(result.error, no.f12.codenavigator.registry.BuildTool.MAVEN) })
            throw MojoFailureException("code-navigator: the task failed; see the output above.")
        }

        if (result.changes.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No changes needed.", noResultsHints(config)))
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
            when (format) {
                OutputFormat.TEXT, OutputFormat.DIFF -> MoveClassFormatter.formatFileMove(result, config)
                OutputFormat.JSON -> MoveClassFormatter.formatFileMove(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.JSON))
                OutputFormat.LLM -> MoveClassFormatter.formatFileMove(result, config.copy(format = no.f12.codenavigator.config.OutputFormat.LLM))
            }
        })
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        fromFile?.let { put("from-file", it) }
        toPackage?.let { put("to-package", it) }
        preview?.let { put("preview", it) }
        moveTests?.let { put("move-tests", it) }
    }

    private fun noResultsHints(config: MoveFileConfig): List<String> = buildList {
        add("Ensure the file path is relative to the project root.")
        add("Check that the file '${config.fromFile}' exists and contains a package declaration.")
        add("Only Kotlin source files (.kt) are supported.")
    }
}
