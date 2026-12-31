package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.annotation.AnnotationExtractor
import no.f12.codenavigator.navigation.branches.BranchScan
import no.f12.codenavigator.navigation.branches.BranchSources
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.decisions.Rings
import no.f12.codenavigator.navigation.decisions.RingsLookup
import no.f12.codenavigator.navigation.effects.EffectKinds
import no.f12.codenavigator.navigation.effects.EffectNode
import no.f12.codenavigator.navigation.effects.EffectsWalker
import no.f12.codenavigator.navigation.effects.OrderedCalls
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.navigation.impact.EntryPointAnnotations
import no.f12.codenavigator.navigation.ktor.KtorRoutes
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/** [body]: what is walked, for a route the handler lambda written at [line] in [method]. */
data class EntryPoint(val name: String, val method: MethodRef, val body: MethodRef, val line: Int?, val isGet: Boolean, val isRoute: Boolean)

/** [cutShort]: calls were not followed past the depth or work limit, so the numbers are at least this. */
data class EntryPointMetrics(
    val entryPoint: EntryPoint,
    val sourceFile: String,
    val choices: List<Choice>,
    val choiceFiles: Map<MethodRef, String>,
    val changes: List<EffectNode.Effect>,
    val cutShort: Boolean,
) {
    fun count(place: Place) = choices.count { it.place == place }

    val systems: List<String> get() = changes.map(Systems::nameOf).distinct()

    /** A database write, an event or a mail: other calls may be a lookup that happens to be sent as a POST. */
    val changesOnGet: Boolean get() = entryPoint.isGet && systems.any { it != "Redis" && !it.startsWith("HTTP ") && !it.startsWith("Remote call ") }
}

/** [metrics]: the ones to show, highest first; [found] and [changing] count all of them. */
data class EntryPointsOutput(
    val metrics: List<EntryPointMetrics>,
    val found: Int,
    val changing: Int,
    val ringsFound: Boolean,
    val details: Boolean,
    val notes: List<String>,
    val skippedFileWarning: String?,
)

/** Shared by EntryPointsTask (Gradle) and EntryPointsMojo (Maven). */
object EntryPointsOrchestrator {

    fun run(config: EntryPointsConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File, projectDir: File, projectConfig: ProjectConfig, branchScan: BranchScan): EntryPointsOutput {
        val classDirectories = taggedDirs.map { it.first }
        val graphResult = CallGraphCache.getOrBuildTagged(File(cacheDir, CallGraphCache.FILE_NAME), taggedDirs)
        val skipped = SkippedFileReporter.report(graphResult.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val graph = graphResult.data
        val calls = OrderedCalls.scan(classDirectories, graph.projectClasses())
        val notes = mutableListOf<String>()
        val inScope = { method: MethodRef -> config.scope.matchesSourceSet(graph.sourceSetOf(method.className) ?: SourceSet.MAIN) }
        val entryPoints = select(config.pattern, detect(graph, calls, classDirectories, inScope), inScope, graph) { pattern ->
            ChangeImpactOrchestrator.seeds(pattern, emptyList(), null, graph, classDirectories, projectDir, notes).methods
        }
        if (entryPoints.isEmpty()) return EntryPointsOutput(emptyList(), 0, 0, false, config.pattern != null, notes, skipped)

        val kinds = EffectKinds(EffectKinds.builtIn(includeReads = true).kinds + EffectKinds.of(projectConfig.effects).kinds)
        val names = entryPoints.flatMap { EffectsWalker(graph, calls, kinds, config.maxDepth).walk(it.body, it.line).sourceFiles.values }.filterNotNull().toSet()
        val functions = BranchSources.filesNamed(names, branchScan.sourceRoots).let { if (it.isEmpty()) emptyList() else branchScan.scan(it) }
        val rings = RingsLookup.of(taggedDirs, projectConfig, cacheDir)
        val measured = entryPoints.map { entry ->
            val result = EffectsWalker(graph, calls, kinds, config.maxDepth, functions, guards = true).walk(entry.body, entry.line.takeIf { entry.isRoute })
            val paths = ChangePaths.of(result.nodes, rings)
            EntryPointMetrics(
                entry, graph.sourceFileOf(entry.method.className), paths.choices, paths.choices.associate { it.method to graph.sourceFileOf(it.method.className) },
                paths.changes, result.truncated || result.cutAtDepth,
            )
        }
        val ranked = measured.sortedWith(
            compareByDescending<EntryPointMetrics> { if (rings.outermost != null) it.count(Place.IN) else 0 }.thenByDescending { it.choices.size }.thenBy { it.entryPoint.name },
        )
        val shown = if (config.all || config.pattern != null) ranked else ranked.filter { it.changes.isNotEmpty() }
        return EntryPointsOutput(
            shown.take(config.top), measured.size, measured.count { it.changes.isNotEmpty() }, rings.outermost != null, config.pattern != null,
            notes + listOfNotNull("${shown.size - config.top} more not shown.".takeIf { shown.size > config.top }), skipped,
        )
    }

    private fun detect(graph: CallGraph, calls: OrderedCalls, classDirectories: List<File>, inScope: (MethodRef) -> Boolean): List<EntryPoint> {
        val routes = KtorRoutes.scan(classDirectories, graph)
        val handlers = if (routes.isEmpty) emptyList() else calls.methods().filter(inScope).flatMap { registrar ->
            calls.of(registrar).filter { KtorRoutes.isVerb(it.callee) }.flatMap { call ->
                call.lambdaBodies.flatMap { body ->
                    routes.endpointsOf(body).map { EntryPoint("${it.verb} ${it.path}", graph.sourceMethodOf(registrar), body, call.line, it.verb == "GET", isRoute = true) }
                }
            }
        }
        val annotated = AnnotationExtractor.scanAll(classDirectories).methodAnnotations.mapNotNull { (method, annotations) ->
            val reason = EntryPointAnnotations.match(annotations)?.takeUnless { it.substringAfter('@') in SETUP }
            if (reason == null || !inScope(method)) null
            else method(method, graph).let { it.copy(name = "$reason ${it.name}", isGet = reason.substringAfter('@') in GETS) }
        }
        return (handlers + annotated).distinctBy { it.name to it.body }
    }

    private fun select(pattern: String?, detected: List<EntryPoint>, inScope: (MethodRef) -> Boolean, graph: CallGraph, seeds: (String) -> Set<MethodRef>): List<EntryPoint> {
        if (pattern == null) return detected
        val routes = detected.filter { it.isRoute && it.name.contains(pattern, ignoreCase = true) }
        if ('/' in pattern) return routes
        val methods = seeds(pattern).map(graph::sourceMethodOf).filter { inScope(it) && !it.isGenerated(treatLambdaBodyAsGenerated = true, treatInitializersAsGenerated = true) }.distinct()
        return detected.filter { it.method in methods }.ifEmpty { methods.map { method(it, graph) } }.ifEmpty { routes }
    }

    private fun method(method: MethodRef, graph: CallGraph) =
        EntryPoint(method.qualifiedName, method, method, graph.lineNumberOf(method), isGet = false, isRoute = false)

    /** Run once while the application starts: no use case. */
    private val SETUP = setOf("Bean", "PostConstruct", "Startup")
    private val GETS = setOf("GetMapping", "GET", "Get")
}
