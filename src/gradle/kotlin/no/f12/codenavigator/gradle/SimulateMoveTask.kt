package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.bytecode.RootPackageDetector
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.dsm.DsmDependencyExtractor
import no.f12.codenavigator.navigation.dsm.SimulateMoveOrchestrator
import no.f12.codenavigator.navigation.dsm.SimulateMoveConfig
import no.f12.codenavigator.navigation.dsm.SimulateMoveFormatter
import no.f12.codenavigator.navigation.types.ClassName
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class SimulateMoveTask : CodeNavigatorTask() {

    @Option(option = "type", description = "Class to simulate moving (simple or fully qualified name)")
    @get:Internal
    var type: String? = null

    @Option(option = "to-package", description = "Target package (dot-separated)")
    @get:Internal
    var toPackage: String? = null

    @Option(option = "package-filter", description = "Only include packages under this prefix")
    @get:Internal
    var packageFilter: String? = null

    @Option(option = "dsm-depth", description = "Package grouping depth")
    @get:Internal
    var dsmDepth: String? = null

    @Option(option = "root-package", description = "Deprecated: use package-filter instead")
    @get:Internal
    var rootPackage: String? = null

    @Option(option = "scope", description = "Filter by source set: all (default), prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        type?.let { put("type", it) }
        toPackage?.let { put("to-package", it) }
        packageFilter?.let { put("package-filter", it) }
        dsmDepth?.let { put("dsm-depth", it) }
        rootPackage?.let { put("root-package", it) }
        scope?.let { put("scope", it) }
    }

    @TaskAction
    fun simulateMove() {
        val extension = project.codeNavigatorExtension()
        val rawOptionsMap = buildOptionsMap()
        val cliProps = TaskRegistry.SIMULATE_MOVE.enhanceProperties(rawOptionsMap)
        val props = extension.resolveProperties(cliProps)

        val config = SimulateMoveConfig.parse(props)

        val rawType = rawOptionsMap["type"] ?: config.type
        val reportFile = File(project.layout.buildDirectory.asFile.get(), "cnav/skipped-files.txt")
        logger.quiet(SimulateMoveOrchestrator.output(config, rawType, project.taggedClassDirectories(), loadPlanSteps(), reportFile))
    }

}
