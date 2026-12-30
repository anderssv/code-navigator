package no.f12.codenavigator.gradle

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.effects.ObservedEffectsConfig
import no.f12.codenavigator.navigation.effects.ObservedEffectsFormatter
import no.f12.codenavigator.navigation.effects.ObservedEffectsOrchestrator
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class EffectsObservedTask : CodeNavigatorTask() {

    @Option(option = "spans", description = "The spans of a test run under the OpenTelemetry Java agent: a file or a directory")
    @get:Internal
    var spans: String? = null

    @Option(option = "coverage", description = "The tests' JaCoCo XML report")
    @get:Internal
    var coverage: String? = null

    @Option(option = "scope", description = "Source set: all, prod (production only), test (default: prod)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        spans?.let { put("spans", it) }
        coverage?.let { put("coverage", it) }
        scope?.let { put("scope", it) }
    }

    @TaskAction
    fun effectsObserved() {
        val config = try {
            ObservedEffectsConfig.parse(TaskRegistry.EFFECTS_OBSERVED.enhanceProperties(buildOptionsMap()))
        } catch (e: IllegalArgumentException) {
            throw GradleException("${e.message}\n${TaskRegistry.EFFECTS_OBSERVED.usageHint(BuildTool.GRADLE)}\n" + TaskRegistry.EFFECTS_OBSERVED.renderExamples(BuildTool.GRADLE).joinToString("\n"))
        }
        val output = try {
            ObservedEffectsOrchestrator.run(config, project.taggedClassDirectories(), File(project.layout.buildDirectory.asFile.get(), "cnav"), project.projectDir, projectConfig)
        } catch (e: IllegalArgumentException) {
            throw GradleException(e.message ?: "effects-observed failed")
        }
        logger.quiet(OutputWrapper.formatAndWrap(config.format) { ObservedEffectsFormatter.format(output, it) })
    }
}
