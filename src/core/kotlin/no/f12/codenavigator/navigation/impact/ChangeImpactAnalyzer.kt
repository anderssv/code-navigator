package no.f12.codenavigator.navigation.impact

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
)

/**
 * Everything a change to [seeds] can reach through callers: each method that calls the changed code, directly or
 * through other methods (and through interfaces the changed class implements), with its distance from the change.
 */
object ChangeImpactAnalyzer {

    private const val FIELD = "<field>"
    private val ACCESSOR = Regex("""^(get|set|is)[A-Z].*""")

    /** Constructors, property accessors and field declarations: nobody calling them is not what makes an entry point. */
    private fun isPlumbing(method: MethodRef) =
        method.methodName == FIELD || method.methodName == "<init>" || ACCESSOR.matches(method.methodName)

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
        if (method in cut || isPlumbing(method) || callersOf(method).isNotEmpty()) return null
        return "nothing in the project calls it"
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
    ): ChangeImpact {
        val distance = mutableMapOf<MethodRef, Int>()
        val cut = mutableSetOf<MethodRef>()
        var frontier: Set<MethodRef> = seeds
        directUsers.filter { it !in seeds && it.className !in changedClasses && (filter == null || filter(it)) }
            .forEach { distance[it] = 1 }

        fun callersOf(method: MethodRef): Set<MethodRef> {
            val direct = graph.callersOf(method.className, method.methodName)
            val viaInterfaces = classToInterfaces[method.className].orEmpty().flatMap { graph.callersOf(it, method.methodName) }
            return (direct + viaInterfaces).filterTo(mutableSetOf()) { filter == null || filter(it) }
        }

        var depth = 0
        while (frontier.isNotEmpty() && depth < maxDepth) {
            depth++
            val next = mutableSetOf<MethodRef>()
            for (method in frontier) {
                for (caller in callersOf(method)) {
                    if (caller in seeds || caller.className in changedClasses || caller in distance) continue
                    distance[caller] = depth
                    next += caller
                }
            }
            if (depth == 1) next += distance.filterValues { it == 1 }.keys
            frontier = next
        }
        frontier.filterTo(cut) { method -> callersOf(method).any { it !in distance && it !in seeds && it.className !in changedClasses } }

        val classesWithMethods = distance.keys.filter { it.methodName != FIELD }.map { it.className }.toSet()
        distance.keys.removeAll { it.methodName == FIELD && it.className in classesWithMethods }

        val impacted = distance.map { (method, d) ->
            ImpactedMethod(
                method, d,
                graph.sourceFileOf(method.className).takeIf { it.isNotEmpty() && it != "<unknown>" },
                graph.lineNumberOf(method),
                graph.sourceSetOf(method.className),
                entryReason(method, graph, methodAnnotations, cut, ::callersOf),
            )
        }.sortedWith(compareBy({ it.method.className.toString() }, { it.method.methodName }))

        val entryPoints = impacted.filter { it.entryReason != null }
        val tests = impacted.filter { it.sourceSet == SourceSet.TEST || graph.hasTestAnnotations(it.method.className) }
            .mapTo(sortedSetOf(compareBy { it.toString() })) { it.method.className }

        return ChangeImpact(seeds, impacted, entryPoints, tests, cut.size)
    }
}
