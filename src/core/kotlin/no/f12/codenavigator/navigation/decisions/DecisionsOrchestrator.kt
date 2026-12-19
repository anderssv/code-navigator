package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchSources
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.bytecode.scanProjectClasses
import no.f12.codenavigator.navigation.dsm.RingDiagnosis
import no.f12.codenavigator.navigation.dsm.RingsConfig
import no.f12.codenavigator.navigation.dsm.RingsOrchestrator
import no.f12.codenavigator.navigation.effects.OrderedCalls
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.navigation.ktor.Endpoint
import no.f12.codenavigator.navigation.ktor.KtorRoutes
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** [endpoints]: for a route handler, the endpoints it answers. */
data class EntryPointTree(
    val method: MethodRef,
    val endpoints: List<Endpoint>,
    val ring: Int?,
    val outermost: Boolean,
    val sourceFile: String,
    val line: Int?,
    val nodes: List<DecisionNode>,
)

data class DecisionsOutput(
    val trees: List<EntryPointTree>,
    val target: String,
    val ringsFound: Boolean,
    val notes: List<String>,
    val skippedFileWarning: String?,
    val onlyCandidates: Boolean = false,
)

/** Shared by DecisionsTask (Gradle) and DecisionsMojo (Maven). */
object DecisionsOrchestrator {

    fun run(config: DecisionsConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File, projectDir: File, branchScan: BranchScan): DecisionsOutput {
        val classDirectories = taggedDirs.map { it.first }
        val graphResult = CallGraphCache.getOrBuildTagged(File(cacheDir, CallGraphCache.FILE_NAME), taggedDirs)
        val skipped = SkippedFileReporter.report(graphResult.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val graph = graphResult.data
        val notes = mutableListOf<String>()
        val entryPoints = ChangeImpactOrchestrator.seeds(config.pattern, config.positions, null, graph, classDirectories, projectDir, notes).methods
            .map(graph::sourceMethodOf).distinct()
            .filter { graph.sourceSetOf(it.className) != SourceSet.TEST }
            .filterNot { it.methodName.startsWith("<") || it.isGenerated(treatLambdaBodyAsGenerated = true, treatInitializersAsGenerated = false) }
            .sortedWith(compareBy({ it.className.value }, { graph.lineNumberOf(it) ?: Int.MAX_VALUE }, { it.methodName }))
        val target = listOfNotNull(config.pattern, config.positions.takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.first}:${it.second}" }).joinToString(", ")

        val rings = rings(taggedDirs, projectDir, cacheDir)
        val calls = OrderedCalls.scan(classDirectories, graph.projectClasses())
        val names = DecisionTreeBuilder(graph, calls, emptyList(), rings).sourceFilesFrom(entryPoints)
        val functions = BranchSources.filesNamed(names, branchScan.sourceRoots).let { if (it.isEmpty()) emptyList() else branchScan.scan(it) }
        val builder = DecisionTreeBuilder(graph, calls, functions, rings, config.maxDepth, KtorRoutes.scan(classDirectories, graph))

        val trees = entryPoints.flatMap { listOf(it) + builder.registrarsFrom(it) }.distinct().flatMap { method ->
            fun tree(endpoints: List<Endpoint>, line: Int?, nodes: List<DecisionNode>) = EntryPointTree(
                method, endpoints, rings.ringOf[method.className], rings.isOutermost(method.className),
                graph.sourceFileOf(method.className), line, nodes,
            )
            val handlers = builder.handlersIn(method).map { tree(it.endpoints, it.lambda.line, builder.tree(method, it.lambda)) }
            val own = tree(emptyList(), graph.lineNumberOf(method), builder.tree(method))
            if (own.nodes.isEmpty() && handlers.isNotEmpty()) handlers else listOf(own) + handlers
        }
        return DecisionsOutput(trees, target, rings.outermost != null, notes, skipped, config.onlyCandidates)
    }

    private fun rings(taggedDirs: List<Pair<File, SourceSet>>, projectDir: File, cacheDir: File): Rings {
        val prod = taggedDirs.filter { it.second != SourceSet.TEST }
        val dirs = prod.map { it.first }
        val output = RingsOrchestrator.analyse(
            dirs, scanProjectClasses(dirs), prod, Scope.PROD, emptyList(), RingsConfig.loadFromDirectory(projectDir), File(cacheDir, "skipped-files.txt"), emptyMap(),
        )
        if (output.layering.diagnosis != RingDiagnosis.LAYERED) return Rings(emptyMap(), emptySet())
        val graph = output.graph.withoutCompositionRoots()
        val ports = graph.interfaces.filter { port -> port !in graph.ioClasses && graph.implementedBy[port].orEmpty().any { it in graph.ioClasses } }
        return Rings(output.layering.rings, ports.toSet())
    }
}
