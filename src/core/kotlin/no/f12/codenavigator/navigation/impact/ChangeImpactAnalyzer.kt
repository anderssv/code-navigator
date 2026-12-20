package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.ktor.Endpoint
import no.f12.codenavigator.navigation.ktor.KtorRoutes
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.AnnotationName
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet

data class ImpactedMethod(
    val method: MethodRef,
    /** Call steps from the changed code: 1 = calls it directly. */
    val distance: Int,
    val sourceFile: String?,
    val lineNumber: Int?,
    val sourceSet: SourceSet?,
    /** Why this is an entry point ("spring @GetMapping", "main", "nothing in the project calls it"); null when it isn't one. */
    val entryReason: String? = null,
)

data class ChangeImpact(
    val changed: Set<MethodRef>,
    val impacted: List<ImpactedMethod>,
    /** Prod methods the change reaches that nothing in the project calls, or that a framework invokes. */
    val entryPoints: List<ImpactedMethod>,
    val testClasses: Set<ClassName>,
    /** Impacted methods whose own callers were not followed because of the depth limit. */
    val cutAtDepth: Int,
    /** HTTP endpoints whose handlers the change reaches (Ktor). */
    val endpoints: List<Endpoint> = emptyList(),
    /** Per changed method with side effects: how many of each kind (cnavEffects gives their order). */
    val effects: Map<MethodRef, Map<String, Int>> = emptyMap(),
)

/**
 * Everything a change to [seeds] can reach through callers: each method that calls the changed code, directly or
 * through other methods (and through interfaces the changed class implements), with its distance from the change.
 */
object ChangeImpactAnalyzer {

    private const val FIELD = "<field>"
    private const val NOT_CALLED = "nothing in the project calls it"
    private val OBJECT_METHODS = setOf("toString", "equals", "hashCode")
    private val ACCESSOR = Regex("""^(get|set|is)[A-Z].*""")

    /** Constructors, property accessors and field declarations: nobody calling them is not what makes an entry point. */
    private fun isPlumbing(method: MethodRef) =
        method.methodName == FIELD || method.methodName == "<init>" || method.methodName == "<clinit>" || ACCESSOR.matches(method.methodName)

    private fun entryReason(
        method: MethodRef,
        graph: CallGraph,
        methodAnnotations: Map<MethodRef, Set<AnnotationName>>,
        cut: Set<MethodRef>,
        callersOf: (MethodRef) -> Set<MethodRef>,
    ): String? {
        if (graph.sourceSetOf(method.className) == SourceSet.TEST) return null
        EntryPointAnnotations.match(methodAnnotations[method].orEmpty())?.let { return it }
        if (method.methodName == "main") return "main"
        // Tests calling a prod method (testApplication { module() }) don't make it any less of an entry point.
        if (method in cut || isPlumbing(method) || callersOf(method).any { graph.sourceSetOf(it.className) != SourceSet.TEST }) return null
        return NOT_CALLED
    }

    fun analyze(
        graph: CallGraph,
        seeds: Set<MethodRef>,
        maxDepth: Int,
        filter: ((MethodRef) -> Boolean)? = null,
        classToInterfaces: Map<ClassName, Set<ClassName>> = emptyMap(),
        methodAnnotations: Map<MethodRef, Set<AnnotationName>> = emptyMap(),
        /** Methods that reference the changed type without calling it (field types, signatures): impacted at distance 1. */
        directUsers: Set<MethodRef> = emptySet(),
        /** When a whole class changes, its own methods are part of the change, not impacted by it. */
        changedClasses: Set<ClassName> = emptySet(),
        /** Ktor routes, when the project has any: the endpoints reached and the tests calling them over HTTP. */
        routes: KtorRoutes? = null,
    ): ChangeImpact {
        val distance = mutableMapOf<MethodRef, Int>()
        val cut = mutableSetOf<MethodRef>()
        directUsers.filter { it !in seeds && it.className !in changedClasses && (filter == null || filter(it)) }
            .forEach { distance[it] = 1 }

        fun callersOf(method: MethodRef): Set<MethodRef> {
            val direct = graph.callersOf(method.className, method.methodName)
            // Constructors aren't inherited (every one calls its parent's), and a call on Any.toString/equals/hashCode
            // is every stringification in the project, not a use of this class.
            val supertypes = if (method.methodName == "<init>") emptySet()
            else (classToInterfaces[method.className].orEmpty() + graph.allSupertypesOf(method.className))
                .filterNot { it.value == "java.lang.Object" && method.methodName in OBJECT_METHODS }
            val viaInterfaces = supertypes.flatMap { graph.callersOf(it, method.methodName) }
            return (direct + viaInterfaces).filterTo(mutableSetOf()) { filter == null || filter(it) }
        }

        // 0-1 breadth-first walk: moving from a lambda/coroutine body out to the function it is written in is not a
        // call level, so it costs 0; a real call costs 1. Distances are then in calls as written in the source.
        val queue = ArrayDeque<MethodRef>()
        seeds.forEach { queue.addLast(it) }
        distance.keys.forEach { queue.addLast(it) }
        fun distanceOf(m: MethodRef) = if (m in seeds) 0 else distance.getValue(m)
        val beyondLimit = mutableSetOf<MethodRef>()
        val callSites = distance.keys.toMutableSet()
        while (queue.isNotEmpty()) {
            val method = queue.removeFirst()
            val here = distanceOf(method)
            val source = graph.sourceMethodOf(method)
            for (caller in callersOf(method)) {
                if (caller in seeds || caller.className in changedClasses) continue
                val cost = if (graph.sourceMethodOf(caller) == source) 0 else 1
                val d = here + cost
                if (d > maxDepth) { beyondLimit += method; continue }
                val known = distance[caller]
                if (known != null && known <= d) continue
                distance[caller] = d
                if (cost == 1) callSites += caller
                if (cost == 0) queue.addFirst(caller) else queue.addLast(caller)
            }
        }
        beyondLimit.filterTo(cut) { it !in seeds }

        val classesWithMethods = distance.keys.filter { it.methodName != FIELD }.map { it.className }.toSet()
        distance.keys.removeAll { it.methodName == FIELD && it.className in classesWithMethods }

        // One line per method as written: a lambda, object-expression or coroutine body is shown as the function it
        // is written in, at the line of the call inside it.
        val cutSources = cut.mapTo(mutableSetOf()) { graph.sourceMethodOf(it) }
        val impacted = distance.entries
            .groupBy { graph.sourceMethodOf(it.key) }
            .filterKeys { it !in seeds && it.className !in changedClasses }
            .map { (method, members) ->
                val nearest = members.minWith(compareBy({ it.value }, { it.key !in callSites }, { it.key == method }))
                ImpactedMethod(
                    method, nearest.value,
                    graph.sourceFileOf(method.className).takeIf { it.isNotEmpty() && it != "<unknown>" },
                    graph.lineNumberOf(nearest.key) ?: graph.lineNumberOf(method),
                    graph.sourceSetOf(method.className),
                    entryReason(method, graph, methodAnnotations, cutSources, ::callersOf),
                )
            }.sortedWith(compareBy({ it.method.className.toString() }, { it.method.methodName }))

        // A changed main or handler is an entry point of the change too, though it is not "impacted" by itself.
        val changedEntries = seeds.map { graph.sourceMethodOf(it) }.distinct().mapNotNull { m ->
            val reason = entryReason(m, graph, methodAnnotations, cutSources, ::callersOf)?.takeUnless { it == NOT_CALLED }
            reason?.let { ImpactedMethod(m, 0, graph.sourceFileOf(m.className).takeIf { f -> f.isNotEmpty() && f != "<unknown>" }, graph.lineNumberOf(m), graph.sourceSetOf(m.className), it) }
        }
        val entryPoints = (changedEntries + impacted.filter { it.entryReason != null }).distinctBy { it.method }
        val tests = impacted.filter { it.sourceSet == SourceSet.TEST || graph.hasTestAnnotations(it.method.className) }
            .mapTo(sortedSetOf(compareBy { it.toString() })) { graph.sourceMethodOf(it.method).className }

        val endpoints = routes?.let { r -> (distance.keys + seeds).flatMap { r.endpointsOf(it) }.distinct().sortedBy { "${it.path} ${it.verb}" } }.orEmpty()
        endpoints.forEach { e -> routes!!.testsCalling(e).forEach { tests += it } }

        return ChangeImpact(seeds, impacted, entryPoints, tests, cutSources.size, endpoints)
    }
}
