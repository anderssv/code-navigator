package no.f12.codenavigator.gradle

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.impact.ChangeImpactConfig
import no.f12.codenavigator.navigation.impact.ChangeImpactFormatter
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class ImpactTask : CodeNavigatorTask() {

    @Option(option = "pattern", description = "The class or method you are changing (simple class names are fine). Or give file + line")
    @get:Internal
    var pattern: String? = null

    @Option(option = "file", description = "Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name")
    @get:Internal
    var file: String? = null

    @Option(option = "line", description = "Line in file: the method or class declared or running there")
    @get:Internal
    var line: String? = null

    @Option(option = "changed-since", description = "Impact of every method changed since this git ref (committed or not), e.g. main for a review")
    @get:Internal
    var changedSince: String? = null

    @Option(option = "depth", description = "How many levels of callers to follow")
    @get:Internal
    var depth: String? = null

    @Option(option = "verbose", description = "Also list every entry-point annotation that is checked for")
    @get:Internal
    var verbose: Boolean = false

    @Option(option = "scope", description = "Filter by source set: all (default), prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        pattern?.let { put("pattern", it) }
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        depth?.let { put("depth", it) }
        changedSince?.let { put("changed-since", it) }
        scope?.let { put("scope", it) }
        if (verbose) put("verbose", "true")
    }

    @TaskAction
    fun impact() {
        val config = try {
            ChangeImpactConfig.parse(TaskRegistry.IMPACT.enhanceProperties(buildOptionsMap()))
        } catch (e: IllegalArgumentException) {
            throw GradleException("${e.message}\n${TaskRegistry.IMPACT.usageHint(BuildTool.GRADLE)}\n" + TaskRegistry.IMPACT.renderExamples(BuildTool.GRADLE).joinToString("\n"))
        }
        val output = ChangeImpactOrchestrator.run(config, project.taggedClassDirectories(), File(project.layout.buildDirectory.asFile.get(), "cnav"), project.projectDir)
        output.skippedFileWarning?.let { logger.warn(it) }
        val impact = output.impact
        if (impact == null) {
            logger.quiet(OutputWrapper.emptyResult(config.format, "No class or method found for '${output.target}'.", listOf("Use the class name (Person) or Class.method (Person.actionsOn); the class must be compiled.")))
            return
        }
        logger.quiet(OutputWrapper.formatAndWrap(config.format) { ChangeImpactFormatter.format(impact, it, config.verbose) })
    }
}
