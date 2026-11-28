package no.f12.codenavigator.gradle

import no.f12.codenavigator.config.OutputFormat

import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesConfig
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesOrchestrator
import no.f12.codenavigator.navigation.types.GroupBy
import no.f12.codenavigator.navigation.relations.callgraph.UsageFormatter

import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "Produces console output only")
abstract class FindUsagesTask : CodeNavigatorTask() {

    @Option(option = "owner-class", description = "Class name or pattern — matches method call and field owners (camelCase-aware: MyService matches com.example.MyService)")
    @get:Internal
    var ownerClass: String? = null

    @Option(option = "method", description = "Method name regex")
    @get:Internal
    var method: String? = null

    @Option(option = "field", description = "Field/property name — also finds getter/setter calls")
    @get:Internal
    var field: String? = null

    @Option(option = "type", description = "Find ALL references to a class: calls, fields, casts, signatures (camelCase-aware)")
    @get:Internal
    var type: String? = null

    @Option(option = "outside-package", description = "Exclude callers inside this package")
    @get:Internal
    var outsidePackage: String? = null

    @Option(option = "filter-synthetic", description = "Set false to include synthetic methods (equals, hashCode, copy, componentN, etc.)")
    @get:Internal
    var filterSynthetic: String? = null

    @Option(option = "scope", description = "Filter by source set: all (default), prod (production only), test (test only)")
    @get:Internal
    var scope: String? = null

    @Option(option = "group-by", description = "Group results: none (default, per-reference) or file (collapse to one line per source file with count)")
    @get:Internal
    var groupBy: String? = null

    @Option(option = "raw", description = "Show raw bytecode-level output without collapsing")
    @get:Internal
    var raw: Boolean = false

    @Option(option = "include-impls", description = "When target is an interface, also search usages of implementors")
    @get:Internal
    var includeImpls: Boolean = false

    @Option(option = "file", description = "Source file of the declaration (with line): find usages from a position, e.g. from a diff or stack trace, without the class name")
    @get:Internal
    var file: String? = null

    @Option(option = "line", description = "Line in file: the method or class declared or running there")
    @get:Internal
    var line: String? = null

    override fun taskOptionsMap(): Map<String, String?> = buildMap {
        file?.let { put("file", it) }
        line?.let { put("line", it) }
        ownerClass?.let { put("owner-class", it) }
        method?.let { put("method", it) }
        field?.let { put("field", it) }
        type?.let { put("type", it) }
        outsidePackage?.let { put("outside-package", it) }
        filterSynthetic?.let { put("filter-synthetic", it) }
        scope?.let { put("scope", it) }
        groupBy?.let { put("group-by", it) }
        if (raw) put("raw", "true")
        if (includeImpls) put("include-impls", "true")
    }

    @TaskAction
    fun findUsages() {
        val config = try {
            FindUsagesConfig.parse(
                TaskRegistry.FIND_USAGES.enhanceProperties(
                    no.f12.codenavigator.navigation.relations.callgraph.SourcePositionResolver.toUsageProperties(
                        project.taggedClassDirectories().map { it.first }, buildOptionsMap(), project.projectDir,
                    ),
                ),
            )
        } catch (e: IllegalArgumentException) {
            val taskName = TaskRegistry.FIND_USAGES.taskName(BuildTool.GRADLE)
            throw GradleException(
                "${e.message}\n" +
                    "Usage: ./gradlew $taskName --owner-class=<class> [--method=<name>] [--field=<name>]\n" +
                    "       ./gradlew $taskName --type=<class>\n" +
                    "       ./gradlew $taskName --file=<path/to/File.kt> --line=<N>",
            )
        }

        val taggedDirs = project.taggedClassDirectories()
        val buildDir = project.layout.buildDirectory.asFile.get()
        val cacheDir = File(buildDir, "cnav")

        val output = FindUsagesOrchestrator.run(config, taggedDirs, cacheDir)
        output.skippedFileWarning?.let { logger.warn(it) }

        if (output.usages.isEmpty() && output.implementations.isEmpty()) {
            val target = UsageFormatter.noResultsTarget(config.ownerClass, config.method, config.field, config.type)
            val hints = UsageFormatter.noResultsHints(config.ownerClass, config.method, config.field, config.type)
            logger.quiet(OutputWrapper.emptyResult(config.format, "No usages found for '$target'.", hints))
            return
        }

        val smartResult = output.toSmartResult()

        logger.quiet(OutputWrapper.formatAndWrap(config.format) { format ->
            when (format) {
                OutputFormat.TEXT, OutputFormat.DIFF -> when {
                    config.groupBy == GroupBy.FILE -> UsageFormatter.formatSummary(output.usages)
                    config.raw -> UsageFormatter.format(output.usages)
                    else -> UsageFormatter.formatSmartUsages(smartResult, output.collapsed)
                }
                OutputFormat.JSON -> when {
                    config.groupBy == GroupBy.FILE -> UsageFormatter.formatSummaryJson(output.usages)
                    config.raw -> UsageFormatter.formatJson(output.usages)
                    else -> UsageFormatter.formatSmartUsagesJson(smartResult, output.collapsed)
                }
                OutputFormat.LLM -> UsageFormatter.summaryLine(output.usages) + "\n" + when {
                    config.groupBy == GroupBy.FILE -> UsageFormatter.formatSummaryLlm(output.usages)
                    config.raw -> UsageFormatter.formatLlm(output.usages)
                    else -> UsageFormatter.formatSmartUsagesLlm(smartResult, output.collapsed)
                }
            }
        })
    }
}
