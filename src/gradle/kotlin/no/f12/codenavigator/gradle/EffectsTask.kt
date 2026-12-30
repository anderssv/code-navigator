package no.f12.codenavigator.gradle

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.effects.EffectsConfig
import no.f12.codenavigator.navigation.effects.EffectsFormatter
import no.f12.codenavigator.navigation.effects.EffectsOrchestrator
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
abstract class EffectsTask @Inject constructor(
    private val workerExecutor: WorkerExecutor,
) : CodeNavigatorTask() {

    @get:Classpath
    abstract val psiClasspath: ConfigurableFileCollection

    @Option(option = "pattern", description = "The method (Class.method) whose effects to list, or a class for all its methods")
    @get:Internal
    var pattern: String? = null

    @Option(option = "file", description = "Source file of the method (with line)")
    @get:Internal
    var file: String? = null

    @Option(option = "line", description = "Line in file: the method declared or running there")
    @get:Internal
    var line: String? = null

    @Option(option = "changed-since", description = "Effects of every method changed since this git ref (committed or not)")
    @get:Internal
    var changedSince: String? = null

    @Option(option = "maxdepth", description = "How deep to follow project methods")
    @get:Internal
    var maxdepth: String? = null

    @Option(option = "include-reads", description = "Also list database reads")
    @get:Internal
    var includeReads: Boolean = false

    @Option(option = "scope", description = "Source set: all, prod (production only), test (default: prod)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        changedSince?.let { put("changed-since", it) }
        maxdepth?.let { put("maxdepth", it) }
        if (includeReads) put("include-reads", null)
        scope?.let { put("scope", it) }
    }

    @TaskAction
    fun effects() {
        val config = try {
            EffectsConfig.parse(TaskRegistry.EFFECTS.enhanceProperties(buildOptionsMap()))
        } catch (e: IllegalArgumentException) {
            throw GradleException("${e.message}\n${TaskRegistry.EFFECTS.usageHint(BuildTool.GRADLE)}\n" + TaskRegistry.EFFECTS.renderExamples(BuildTool.GRADLE).joinToString("\n"))
        }
        val output = EffectsOrchestrator.run(
            config, project.taggedClassDirectories(), File(project.layout.buildDirectory.asFile.get(), "cnav"), project.projectDir, projectConfig,
            project.workerBranchScan(workerExecutor, psiClasspath, temporaryDir),
        )
        output.skippedFileWarning?.let { logger.warn(it) }
        if (output.results.isEmpty()) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "No method found for '${output.target}'.", output.notes.ifEmpty { listOf("Use Class.method (OrderService.approve); the class must be compiled.") }))
            return
        }
        logger.quiet(OutputWrapper.formatAndWrap(config.format) { EffectsFormatter.output(output, it) })
    }
}
