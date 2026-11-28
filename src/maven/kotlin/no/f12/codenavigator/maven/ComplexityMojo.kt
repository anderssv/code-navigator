package no.f12.codenavigator.maven

import no.f12.codenavigator.history.RunMetrics
import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.complexity.ClassComplexityAnalyzer
import no.f12.codenavigator.navigation.complexity.ComplexityConfig
import no.f12.codenavigator.navigation.complexity.ComplexityFormatter
import no.f12.codenavigator.navigation.bytecode.LambdaCollapser
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import org.apache.maven.plugin.AbstractMojo
import org.apache.maven.plugin.MojoFailureException
import org.apache.maven.plugins.annotations.Execute
import org.apache.maven.plugins.annotations.LifecyclePhase
import org.apache.maven.plugins.annotations.Mojo
import org.apache.maven.plugins.annotations.Parameter
import org.apache.maven.project.MavenProject
import java.io.File

@Mojo(name = "complexity")
@Execute(phase = LifecyclePhase.TEST_COMPILE)
class ComplexityMojo : AbstractMojo() {

    @Parameter(defaultValue = "\${project}", readonly = true, required = true)
    private lateinit var project: MavenProject

    @Parameter(property = "pattern")
    private var pattern: String? = null

    @Parameter(property = "project-only")
    private var projectOnly: String? = null

    @Parameter(property = "detail")
    private var detail: String? = null

    @Parameter(property = "top")
    private var top: String? = null

    @Parameter(property = "format")
    private var format: String? = null


    @Parameter(property = "collapse-lambdas")
    private var collapseLambdas: String? = null

    @Parameter(property = "scope")
    private var scope: String? = null

    @Parameter(property = "no-compare")
    private var noCompare: String? = null

    @Parameter(property = "compare-with")
    private var compareWith: String? = null

    @Parameter(property = "trend")
    private var trend: String? = null

    override fun execute() {
        project.checkStaleness(log)

        val taggedDirs = project.taggedClassDirectories()
        if (taggedDirs.isEmpty()) {
            log.warn("Classes directory does not exist: ${File(project.build.outputDirectory)} — run 'mvn compile' first.")
            return
        }

        val props = TaskRegistry.COMPLEXITY.enhanceProperties(project.applyConfigDefaults(TaskRegistry.COMPLEXITY, buildPropertyMap()))
        val config = try {
            ComplexityConfig.parse(props)
        } catch (e: IllegalArgumentException) {
            throw MojoFailureException(e.message)
        }

        val result = CallGraphCache.getOrBuildTagged(File(project.build.directory, "cnav/" + no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache.FILE_NAME), taggedDirs)
        val reportFile = File(project.build.directory, "cnav/skipped-files.txt")
        SkippedFileReporter.report(result.skippedFiles, reportFile)?.let { log.warn(it) }
        val graph = result.data

        val rawResults = ClassComplexityAnalyzer.analyze(
            graph = graph,
            classPattern = config.classPattern,
            projectOnly = config.projectOnly,
        )
        val collapsed = if (config.collapseLambdas) LambdaCollapser.collapseComplexity(rawResults) else rawResults
        val filtered = collapsed.filter { graph.sourceSetOf(it.className)?.let { ss -> config.scope.matchesSourceSet(ss) } ?: true }
        val truncated = filtered.take(config.top)

        if (truncated.isEmpty()) {
            println(OutputWrapper.emptyResult(config.format, "No matching classes found."))
            project.reportComparison("complexity", props, RunMetrics.complexity(filtered), config.format)
            return
        }

        println(OutputWrapper.formatAndWrap(config.format) { format ->
    when (format) {
        OutputFormat.TEXT, OutputFormat.DIFF -> ComplexityFormatter.format(truncated)
        OutputFormat.JSON -> ComplexityFormatter.formatJson(truncated)
        OutputFormat.LLM -> ComplexityFormatter.formatLlm(truncated)
    }
})
        project.reportComparison("complexity", props, RunMetrics.complexity(filtered), config.format)
    }

    private fun buildPropertyMap(): Map<String, String?> = buildMap {
        noCompare?.let { put("no-compare", it) }
        compareWith?.let { put("compare-with", it) }
        trend?.let { put("trend", it) }
        pattern?.let { put("pattern", it) }
        projectOnly?.let { put("project-only", it) }
        detail?.let { put("detail", it) }
        top?.let { put("top", it) }
        collapseLambdas?.let { put("collapse-lambdas", it) }
        format?.let { put("format", it) }
        scope?.let { put("scope", it) }
    }
}
