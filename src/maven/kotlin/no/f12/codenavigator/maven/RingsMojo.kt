package no.f12.codenavigator.maven

import no.f12.codenavigator.history.RunMetrics
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.dsm.HexRingFormatter
import no.f12.codenavigator.navigation.dsm.HexRingsOutput
import no.f12.codenavigator.navigation.dsm.RingsAnalysis
import no.f12.codenavigator.navigation.dsm.RingsOrchestrator
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "rings")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class RingsMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "format")
    private var format: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    @Parameter(property = "plan-file")
    private var planFile: String? = null

    @Parameter(property = "mode")
    private var mode: String? = null

    @Parameter(property = "bootstrap-config")
    private var bootstrapConfig: String? = null

    @Parameter(property = "fail-on-violation")
    private var failOnViolation: String? = null

    @Parameter(property = "max-violations")
    private var maxViolations: String? = null

    @Parameter(property = "no-compare")
    private var noCompare: String? = null

    @Parameter(property = "compare-with")
    private var compareWith: String? = null

    @Parameter(property = "trend")
    private var trend: String? = null

    override fun execute() {
        project.checkStaleness(log)

        val props = TaskRegistry.RINGS.enhanceProperties(project.applyConfigDefaults(TaskRegistry.RINGS, buildPropertyMap()))
        val outputFormat = ParamDef.parseFormat(props)
        val scopeFilter = TaskRegistry.RINGS.scope(props)
        require(props["mode"] == null) {
            "cnav:rings no longer has a mode option. It now detects hexagonal rings from dependency " +
                "inversions; the old emergent/package modes were both topological depth, which is a " +
                "different measurement. Remove -Dmode from the invocation."
        }
        val bootstrap = no.f12.codenavigator.registry.TaskRegistry.BOOTSTRAP_CONFIG.parseFrom(props)
        val failOnViolationVal = TaskRegistry.FAIL_ON_VIOLATION.parseFrom(props)
        val maxViolationsVal = TaskRegistry.MAX_VIOLATIONS.parseFrom(props)

        val taggedDirs = project.taggedClassDirectories()
        val classDirectories = taggedDirs.filter { scopeFilter.matchesSourceSet(it.second) }.map { it.first }

        if (classDirectories.isEmpty() || classDirectories.none { it.exists() }) {
            log.warn("Classes directory does not exist — run 'mvn compile' first.")
            return
        }

        val reportFile = File(project.build.directory, "cnav/skipped-files.txt")
        val analysis = RingsOrchestrator.run(taggedDirs, scopeFilter, bootstrap, project.loadPlanSteps(planFile), project.projectConfig(), reportFile)

        val (output, violationCount) = when (analysis) {
            is RingsAnalysis.Bootstrap -> analysis.configJson to 0
            is RingsAnalysis.Hexagonal -> render(analysis.output, outputFormat)
        }

        println(OutputWrapper.wrap(output, outputFormat))
        (analysis as? RingsAnalysis.Hexagonal)?.let { project.reportComparison("rings", props + ("scope" to scopeFilter.name.lowercase()), RunMetrics.rings(it.output), outputFormat) }

        if (failOnViolationVal && violationCount > maxViolationsVal) {
            throw MojoFailureException("cnav:rings found $violationCount violation(s), exceeding --max-violations=$maxViolationsVal")
        }
    }

    private fun render(output: HexRingsOutput, format: OutputFormat): Pair<String, Int> {
        output.skippedFileWarning?.let { log.warn(it) }
        return HexRingFormatter.format(output, format) to output.layering.violations.size
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        noCompare?.let { put("no-compare", it) }
        compareWith?.let { put("compare-with", it) }
        trend?.let { put("trend", it) }
        format?.let { put("format", it) }
        scope?.let { put("scope", it) }
        planFile?.let { put("plan-file", it) }
        mode?.let { put("mode", it) }
        bootstrapConfig?.let { put("bootstrap-config", it) }
        failOnViolation?.let { put("fail-on-violation", it) }
        maxViolations?.let { put("max-violations", it) }
    }
}
