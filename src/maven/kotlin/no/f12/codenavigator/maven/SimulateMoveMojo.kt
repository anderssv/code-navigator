package no.f12.codenavigator.maven

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.bytecode.RootPackageDetector
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.dsm.DsmDependencyExtractor
import no.f12.codenavigator.navigation.dsm.SimulateMoveAnalyzer
import no.f12.codenavigator.navigation.dsm.SimulateMoveConfig
import no.f12.codenavigator.navigation.dsm.SimulateMoveFormatter
import no.f12.codenavigator.navigation.types.ClassName
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "simulate-move")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class SimulateMoveMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "type")
    private var type: String? = null

    @Parameter(property = "to-package")
    private var toPackage: String? = null

    @Parameter(property = "package-filter")
    private var packageFilter: String? = null

    @Parameter(property = "dsm-depth")
    private var depth: String? = null

    @Parameter(property = "root-package")
    private var rootPackage: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    @Parameter(property = "plan-file")
    private var planFile: String? = null

    override fun execute() {
        project.checkStaleness(log)

        val config = SimulateMoveConfig.parse(TaskRegistry.SIMULATE_MOVE.enhanceProperties(project.applyConfigDefaults(TaskRegistry.SIMULATE_MOVE, buildPropertyMap())))

        val reportFile = File(project.build.directory, "cnav/skipped-files.txt")
        println(no.f12.codenavigator.navigation.dsm.SimulateMoveOrchestrator.output(config, type ?: config.type, project.taggedClassDirectories(), project.loadPlanSteps(planFile), reportFile))
    }


    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        format?.let { put("format", it) }
        type?.let { put("type", it) }
        toPackage?.let { put("to-package", it) }
        packageFilter?.let { put("package-filter", it) }
        depth?.let { put("dsm-depth", it) }
        rootPackage?.let { put("root-package", it) }
        scope?.let { put("scope", it) }
        planFile?.let { put("plan-file", it) }
    }
}
