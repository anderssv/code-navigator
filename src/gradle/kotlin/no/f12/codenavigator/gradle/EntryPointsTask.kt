package no.f12.codenavigator.gradle

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.entrypoints.EntryPointsConfig
import no.f12.codenavigator.navigation.entrypoints.EntryPointsFormatter
import no.f12.codenavigator.navigation.entrypoints.EntryPointsOrchestrator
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
abstract class EntryPointsTask @Inject constructor(
    private val workerExecutor: WorkerExecutor,
) : CodeNavigatorTask() {

    @get:Classpath
    abstract val psiClasspath: ConfigurableFileCollection

    @Option(option = "pattern", description = "Only these, with their choices listed: part of a route (POST /orders), a class, or any Class.method")
    @get:Internal
    var pattern: String? = null

    @Option(option = "maxdepth", description = "How deep to follow project methods")
    @get:Internal
    var maxdepth: String? = null

    @Option(option = "all", description = "Also list the entry points that change nothing")
    @get:Internal
    var all: Boolean = false

    @Option(option = "top", description = "Max results")
    @get:Internal
    var top: String? = null

    @Option(option = "scope", description = "Whose entry points to list: prod (default), test or all")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        pattern?.let { put("pattern", it) }
        maxdepth?.let { put("maxdepth", it) }
        if (all) put("all", "true")
        top?.let { put("top", it) }
        scope?.let { put("scope", it) }
    }

    @TaskAction
    fun entryPoints() {
        val config = try {
            EntryPointsConfig.parse(TaskRegistry.ENTRY_POINTS.enhanceProperties(buildOptionsMap()))
        } catch (e: IllegalArgumentException) {
            throw GradleException("${e.message}\n${TaskRegistry.ENTRY_POINTS.usageHint(BuildTool.GRADLE)}\n" + TaskRegistry.ENTRY_POINTS.renderExamples(BuildTool.GRADLE).joinToString("\n"))
        }
        val output = EntryPointsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.layout.buildDirectory.asFile.get(), "cnav"), project.projectDir, projectConfig,
            project.workerBranchScan(workerExecutor, psiClasspath, temporaryDir),
        )
        output.skippedFileWarning?.let { logger.warn(it) }
        logger.quiet(OutputWrapper.formatAndWrap(config.format) { EntryPointsFormatter.output(output, it) })
    }
}
