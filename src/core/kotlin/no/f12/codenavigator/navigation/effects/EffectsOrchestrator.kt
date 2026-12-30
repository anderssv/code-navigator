package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchSources
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** [results]: one per method asked for; [kinds]: what was looked for, for "none found". */
data class EffectsOutput(
    val results: List<EffectsResult>,
    val kinds: List<String>,
    val target: String,
    val notes: List<String>,
    val skippedFileWarning: String?,
)

/** Shared by EffectsTask (Gradle) and EffectsMojo (Maven). */
object EffectsOrchestrator {

    fun run(config: EffectsConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File, projectDir: File, projectConfig: ProjectConfig, branchScan: BranchScan?): EffectsOutput {
        val classDirectories = taggedDirs.map { it.first }
        val graphResult = CallGraphCache.getOrBuildTagged(File(cacheDir, CallGraphCache.FILE_NAME), taggedDirs)
        val skipped = SkippedFileReporter.report(graphResult.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val graph = graphResult.data
        val notes = mutableListOf<String>()
        val seeds = ChangeImpactOrchestrator.seeds(config.pattern, config.positions, config.changedSince, graph, classDirectories, projectDir, notes).methods
            .filter { config.scope.matchesSourceSet(graph.sourceSetOf(it.className) ?: SourceSet.MAIN) }
            .filterNot { it.isGenerated(treatLambdaBodyAsGenerated = true, treatInitializersAsGenerated = false) }
            .sortedBy { it.qualifiedName }
        val target = listOfNotNull(config.pattern, config.positions.takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.first}:${it.second}" }, config.changedSince?.let { "changes since $it" }).joinToString(", ")
        val kinds = EffectKinds(EffectKinds.builtIn(config.includeReads).kinds + EffectKinds.of(projectConfig.effects).kinds)
        val calls = OrderedCalls.scan(classDirectories, graph.projectClasses())

        // Two passes: the walk says which source files matter, and only those are scanned for branches.
        val firstPass = seeds.map { EffectsWalker(graph, calls, kinds, config.maxDepth).walk(it) }
        val functions = branchScan?.let { scan ->
            val names = firstPass.flatMap { it.sourceFiles.values }.filterNotNull().toSet()
            val files = BranchSources.filesNamed(names, scan.sourceRoots)
            if (files.isEmpty()) emptyList() else scan.scan(files)
        }
        val results = if (functions == null) firstPass else seeds.map { EffectsWalker(graph, calls, kinds, config.maxDepth, functions).walk(it) }
        return EffectsOutput(results, kinds.kinds.map { it.name }, target, notes, skipped)
    }
}
