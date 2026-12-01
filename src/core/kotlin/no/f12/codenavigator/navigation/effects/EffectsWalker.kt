package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

/** What a method does to the outside world, in order: effects, and the lambda levels they run inside. */
sealed interface EffectNode {
    /** A side effect: [call] (the library call) made in [inMethod] at [line]; [detail] e.g. the HTTP path. */
    data class Effect(val kind: String, val call: MethodRef, val inMethod: MethodRef, val line: Int?, val detail: String?) : EffectNode

    /** A lambda passed to [function], called from [inMethod] at [line], with the effects that run inside it. */
    data class Level(val function: MethodRef, val inMethod: MethodRef, val line: Int?, val children: List<EffectNode>) : EffectNode {
        /** As written in the source: without the `${'$'}default` bridge or a value-class `-hash` the compiler adds. */
        val name: String get() = function.methodName.removeSuffix("${'$'}default").substringBefore('-')
    }
}

data class EffectsResult(val root: MethodRef, val nodes: List<EffectNode>, val sourceFiles: Map<MethodRef, String?>)

/**
 * Walks a method's calls in bytecode order, depth-first into project methods and lambda bodies. A project function
 * taking a lambda is walked itself, with the lambda's effects spliced in where it calls the function value, so its
 * own effects before and after (a commit) keep their place. A library function taking a lambda can't be seen into:
 * its level holds only the lambda's effects. Levels without effects are dropped.
 */
class EffectsWalker(
    private val graph: CallGraph,
    private val calls: OrderedCalls,
    private val kinds: EffectKinds,
    private val maxDepth: Int = 10,
) {

    private val files = mutableMapOf<MethodRef, String?>()

    fun walk(root: MethodRef): EffectsResult = EffectsResult(root, walk(root, emptyList(), 0, emptySet()), files.toMap())

    private fun walk(method: MethodRef, splice: List<MethodRef>, depth: Int, stack: Set<MethodRef>): List<EffectNode> {
        if (method in stack || depth > maxDepth) return emptyList()
        val inside = stack + method
        files[method] = graph.sourceFileOf(method.className)
        val out = mutableListOf<EffectNode>()
        var spliced = false
        val ordered = calls.of(method)
        for ((index, call) in ordered.withIndex()) {
            val kind = kinds.match(call.callee)
            if (kind != null) {
                out += EffectNode.Effect(kind.name, call.callee, method, call.line, detail(kind, ordered, index))
                continue
            }
            if (call.invokesFunction && splice.isNotEmpty()) {
                spliced = true
                splice.forEach { out += walk(it, emptyList(), depth + 1, inside) }
                continue
            }
            val target = projectMethod(call.callee)
            if (call.lambdaBodies.isNotEmpty()) {
                val children = if (target != null) walk(target, call.lambdaBodies, depth + 1, inside)
                else call.lambdaBodies.flatMap { walk(it, emptyList(), depth + 1, inside) }
                if (children.isNotEmpty()) out += EffectNode.Level(call.callee, method, call.line, children)
            } else if (target != null) {
                out += walk(target, emptyList(), depth + 1, inside)
            }
        }
        // A project function that never calls its function value here (it stores or passes it on): its lambdas' effects
        // still happen, after what's visible.
        if (!spliced && splice.isNotEmpty()) splice.forEach { out += walk(it, emptyList(), depth + 1, inside) }
        return out
    }

    /** The project method a call runs: declared on the called class or inherited from a project supertype. */
    private fun projectMethod(callee: MethodRef): MethodRef? {
        if (callee.methodName in graph.declaredMethodsOf(callee.className)) return callee
        return graph.allSupertypesOf(callee.className).firstOrNull { callee.methodName in graph.declaredMethodsOf(it) }?.let { MethodRef(it, callee.methodName) }
    }

    /** For an HTTP call, the URL or path among the strings the method loads before it. */
    private fun detail(kind: EffectKind, ordered: List<OrderedCall>, index: Int): String? {
        if (kind.name != "HTTP") return null
        return ordered.subList(maxOf(0, index - 8), index + 1).flatMap { it.strings }.lastOrNull { '/' in it }
    }
}
