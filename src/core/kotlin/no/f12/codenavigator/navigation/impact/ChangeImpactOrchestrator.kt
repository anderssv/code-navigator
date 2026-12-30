package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.navigation.annotation.AnnotationExtractor
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.changedsince.GitChangedLines
import no.f12.codenavigator.navigation.ktor.KtorRoutes
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesConfig
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesOrchestrator
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.relations.callgraph.SourcePositionResolver
import no.f12.codenavigator.navigation.relations.implementors.InterfaceRegistryCache
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.GroupBy
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

data class ChangeImpactOutput(
    val impact: ChangeImpact?,
    /** What was looked for, for the "not found" message. */
    val target: String,
    val skippedFileWarning: String?,
    /** Positions that point at nothing to analyse (imports, blank lines), each with why it was skipped. */
    val notes: List<String> = emptyList(),
)

object ChangeImpactOrchestrator {

    private sealed interface Target {
        data class Method(val classPattern: String, val name: String) : Target
        data class Type(val classPattern: String) : Target
    }

    fun run(config: ChangeImpactConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File, projectConfig: ProjectConfig, projectDir: File? = null): ChangeImpactOutput {
        val classDirectories = taggedDirs.map { it.first }
        val result = CallGraphCache.getOrBuildTagged(File(cacheDir, CallGraphCache.FILE_NAME), taggedDirs)
        val skipped = SkippedFileReporter.report(result.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val graph = result.data

        val targetText = listOfNotNull(config.pattern, config.positions.takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.first}:${it.second}" }, config.changedSince?.let { "changes since $it" }).joinToString(", ")
        val notes = mutableListOf<String>()
        val (seeds, typeClasses) = seeds(config.pattern, config.positions, config.changedSince, graph, classDirectories, projectDir, notes)
        if (seeds.isEmpty()) return ChangeImpactOutput(null, targetText, skipped, notes)

        val directUsers = if (typeClasses.isNotEmpty()) typeUsers(typeClasses.toList(), taggedDirs, cacheDir) else emptySet()
        val interfaces = InterfaceRegistryCache.getOrBuild(File(cacheDir, "interface-registry.cache"), classDirectories).data
        val annotations = AnnotationExtractor.scanAll(classDirectories)

        val impact = ChangeImpactAnalyzer.analyze(
            graph, seeds, config.depth,
            filter = filter(graph, config.scope),
            classToInterfaces = interfaces.classToInterfacesMap(),
            methodAnnotations = annotations.methodAnnotations,
            directUsers = directUsers,
            changedClasses = typeClasses,
            routes = KtorRoutes.scan(classDirectories, graph).takeUnless { it.isEmpty },
        )
        // The changed list is what was written: in scope, and a lambda or anonymous body as the function around it.
        val inScope = impact.changed.filter { config.scope.matchesSourceSet(graph.sourceSetOf(it.className) ?: SourceSet.MAIN) }
            .map { graph.sourceMethodOf(it) }.toSet()
        return ChangeImpactOutput(impact.copy(changed = inScope, effects = effectCounts(graph, classDirectories, inScope, projectConfig)), targetText, skipped, notes)
    }

    /** How many effects of each kind every changed method has, without branches: the order is cnavEffects' job. */
    fun effectCounts(graph: CallGraph, classDirectories: List<File>, changed: Set<MethodRef>, projectConfig: ProjectConfig): Map<MethodRef, Map<String, Int>> {
        val kinds = no.f12.codenavigator.navigation.effects.EffectKinds(
            no.f12.codenavigator.navigation.effects.EffectKinds.builtIn().kinds + no.f12.codenavigator.navigation.effects.EffectKinds.of(projectConfig.effects).kinds,
        )
        val calls = no.f12.codenavigator.navigation.effects.OrderedCalls.scan(classDirectories, graph.projectClasses())
        // A changed lambda or anonymous class body belongs to the function it is written in, which is walked instead.
        return changed.map { graph.sourceMethodOf(it) }.distinct()
            .filterNot { it.isGenerated(treatLambdaBodyAsGenerated = true, treatInitializersAsGenerated = false) }.associateWith { method ->
            // Each effect once, however many paths reach it.
            val counts = no.f12.codenavigator.navigation.effects.EffectsWalker(graph, calls, kinds).walk(method).nodes.effects().distinct().groupingBy { it.kind }.eachCount()
            // Always in the order of the kinds, not of where they happen to occur.
            val order = kinds.kinds.map { it.name }.distinct()
            counts.entries.sortedBy { order.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }.associate { it.key to it.value }
        }.filterValues { it.isNotEmpty() }
    }

    private fun List<no.f12.codenavigator.navigation.effects.EffectNode>.effects(
        seen: MutableSet<List<no.f12.codenavigator.navigation.effects.EffectNode>> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap()),
    ): List<no.f12.codenavigator.navigation.effects.EffectNode.Effect> {
        if (!seen.add(this)) return emptyList()
        return flatMap { node ->
            when (node) {
                is no.f12.codenavigator.navigation.effects.EffectNode.Effect -> listOf(node)
                is no.f12.codenavigator.navigation.effects.EffectNode.Level -> node.children.effects(seen)
                is no.f12.codenavigator.navigation.effects.EffectNode.Condition -> node.children.effects(seen)
                is no.f12.codenavigator.navigation.effects.EffectNode.Implementation -> node.children.effects(seen)
                is no.f12.codenavigator.navigation.effects.EffectNode.ShownAbove -> node.nodes.effects(seen)
            }
        }
    }

    /** The methods (and, for a class, the class) a target names: what both impact and effects start from. */
    data class Seeds(val methods: Set<MethodRef>, val types: Set<ClassName>)

    /**
     * Methods for a [pattern] (Class, Class.method, several by comma), source [positions], or every method changed
     * since a git ref ([changedSince], needs [projectDir]). Positions that point at nothing are explained in [notes].
     */
    fun seeds(
        pattern: String?,
        positions: List<Pair<String, Int>>,
        changedSince: String?,
        graph: CallGraph,
        classDirectories: List<File>,
        projectDir: File?,
        notes: MutableList<String>,
    ): Seeds {
        val methods = mutableSetOf<MethodRef>()
        val types = mutableSetOf<ClassName>()
        for (target in resolveTargets(pattern, positions, changedSince, classDirectories, projectDir, notes)) {
            when (target) {
                is Target.Method -> matchClassesLoosely(graph, target.classPattern).forEach { cls ->
                    graph.declaredMethodsOf(cls).filter { writtenName(it) == target.name || it == target.name }.mapTo(methods) { MethodRef(cls, it) }
                }
                is Target.Type -> matchClassesLoosely(graph, target.classPattern).forEach { cls ->
                    types += cls
                    graph.declaredMethodsOf(cls).mapTo(methods) { MethodRef(cls, it) }
                }
            }
        }
        return Seeds(methods, types)
    }

    private fun resolveTargets(pattern: String?, positions: List<Pair<String, Int>>, changedSince: String?, classDirectories: List<File>, projectDir: File?, notes: MutableList<String>): List<Target> = buildList {
        if (positions.isNotEmpty()) {
            val index = SourcePositionResolver.index(classDirectories)
            for ((file, line) in positions) {
                when (val at = index.resolve(file, line, SourcePositionResolver.sourceLines(file, projectDir))) {
                    is SourcePositionResolver.Target.None -> notes += "$file:$line is ${at.reason}; skipped"
                    else -> add(fromPosition(at))
                }
            }
        }
        pattern?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { add(fromPattern(it)) }
        if (changedSince != null) {
            val dir = requireNotNull(projectDir) { "changed-since needs the project directory" }
            val index = SourcePositionResolver.index(classDirectories)
            for ((file, lines) in GitChangedLines.run(dir, changedSince)) {
                val source = SourcePositionResolver.sourceLines(file, dir)
                val resolved = lines.mapNotNull { line -> runCatching { index.resolve(file, line, source) }.getOrNull() }
                    .filter { it !is SourcePositionResolver.Target.None }
                val methods = resolved.filterIsInstance<SourcePositionResolver.Target.Method>()
                // Lines outside any method (imports, a new field) only count when nothing in a method changed.
                if (methods.isNotEmpty()) methods.distinct().forEach { add(fromPosition(it)) }
                else resolved.distinct().forEach { add(fromPosition(it)) }
            }
        }
    }

    private fun fromPosition(at: SourcePositionResolver.Target): Target = when (at) {
        is SourcePositionResolver.Target.Method -> Target.Method(at.owner, at.name)
        is SourcePositionResolver.Target.Type -> Target.Type(at.owner)
        is SourcePositionResolver.Target.None -> error("not a declaration")
    }

    private fun fromPattern(pattern: String): Target {
        val last = pattern.substringAfterLast('.')
        return when {
            last.first().isUpperCase() -> Target.Type(pattern)
            !pattern.contains('.') -> Target.Method("", pattern)
            else -> Target.Method(pattern.substringBeforeLast('.'), last)
        }
    }

    /**
     * The class as written: nested classes with a dot (`Outer.Inner`) and a companion's methods on its outer class
     * (`Well.load`, `Well.Companion.load`), which the compiler spells `Outer$Inner` and `Well$Companion`.
     */
    private fun matchClassesLoosely(graph: CallGraph, pattern: String): List<ClassName> {
        val dotted = generateSequence(pattern) { p -> p.lastIndexOf('.').takeIf { it > 0 }?.let { p.replaceRange(it, it + 1, "$") } }.take(4)
        val direct = dotted.flatMap { matchClasses(graph, it) }.toList()
        val companions = direct.flatMap { matchClasses(graph, "$it\$Companion") }
        return (direct + companions).distinct().sortedBy { it.toString() }
    }

    /** `find-UG1cYaw` (a function taking a value class) as written: `find`. */
    private fun writtenName(name: String): String = name.replace(Regex("-[A-Za-z0-9_]{5,8}$"), "")

    /** Exact or simple-name match among project classes (`Person` and `a.b.Person` both find `a.b.Person`). */
    /** An empty pattern (a bare function name) matches every class; the method name narrows it down. */
    private fun matchClasses(graph: CallGraph, pattern: String): List<ClassName> =
        graph.projectClasses().filter { pattern.isEmpty() || it.toString() == pattern || it.toString().endsWith(".$pattern") }.sortedBy { it.toString() }

    private fun typeUsers(classes: List<ClassName>, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File): Set<MethodRef> =
        classes.flatMapTo(mutableSetOf()) { cls ->
            val usages = FindUsagesOrchestrator.run(
                FindUsagesConfig(
                    ownerClass = null, method = null, field = null, type = cls.toString(), outsidePackage = null,
                    filterSynthetic = true, scope = Scope.ALL, groupBy = GroupBy.NONE, raw = true, includeImpls = false,
                    format = no.f12.codenavigator.config.OutputFormat.TEXT,
                ),
                taggedDirs, cacheDir,
            ).usages
            usages.filter { it.callerClass != cls }.map { MethodRef(it.callerClass, it.callerMethod) }
        }

    private fun filter(graph: CallGraph, scope: Scope): (MethodRef) -> Boolean {
        val project = graph.projectClassFilter()
        return { ref ->
            project(ref) &&
                !ref.isGenerated(treatLambdaBodyAsGenerated = false, treatInitializersAsGenerated = false) &&
                (scope == Scope.ALL || scope.matchesSourceSet(graph.sourceSetOf(ref.className) ?: SourceSet.MAIN))
        }
    }
}
