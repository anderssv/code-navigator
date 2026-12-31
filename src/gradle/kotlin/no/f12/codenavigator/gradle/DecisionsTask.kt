package no.f12.codenavigator.gradle

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.decisions.DecisionsConfig
import no.f12.codenavigator.navigation.decisions.DecisionsFormatter
import no.f12.codenavigator.navigation.decisions.DecisionsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor
import java.io.File
import javax.inject.Inject

@DisableCachingByDefault(because = "Produces console output only")
abstract class DecisionsTask @Inject constructor(
    private val workerExecutor: WorkerExecutor,
) : CodeNavigatorTask() {

    @get:Classpath
    abstract val psiClasspath: ConfigurableFileCollection

    @Option(option = "pattern", description = "The entry point (Class.method), or a class for all its methods")
    @get:Internal
    var pattern: String? = null

    @Option(option = "file", description = "Source file of the method (with line)")
    @get:Internal
    var file: String? = null

    @Option(option = "line", description = "Line in file: the method declared or running there")
    @get:Internal
    var line: String? = null

    @Option(option = "maxdepth", description = "How deep to follow project methods")
    @get:Internal
    var maxdepth: String? = null

    @Option(option = "only", description = "Print only the branches worth a look (candidates), without the trees")
    @get:Internal
    var only: String? = null

    @Option(option = "scope", description = "Filter by source set: all, prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        scope?.let { put("scope", it) }
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        maxdepth?.let { put("maxdepth", it) }
        only?.let { put("only", it) }
    }

    @TaskAction
    fun decisions() {
        val config = try {
            DecisionsConfig.parse(TaskRegistry.DECISIONS.enhanceProperties(buildOptionsMap()))
        } catch (e: IllegalArgumentException) {
            throw GradleException("${e.message}\n${TaskRegistry.DECISIONS.usageHint(BuildTool.GRADLE)}\n" + TaskRegistry.DECISIONS.renderExamples(BuildTool.GRADLE).joinToString("\n"))
        }
        val output = DecisionsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.layout.buildDirectory.asFile.get(), "cnav"), project.projectDir, projectConfig,
            project.workerBranchScan(workerExecutor, psiClasspath, temporaryDir),
        )
        output.skippedFileWarning?.let { logger.warn(it) }
        if (output.trees.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "No method found for '${output.target}'.", output.notes.ifEmpty { listOf("Use Class.method (OrderController.submit); the class must be compiled.") }))
            return
        }
        logger.quiet(OutputWrapper.formatAndWrap(config.format) { DecisionsFormatter.output(output, it) })
    }
}
