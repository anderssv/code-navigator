package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.branches.Branch
import no.f12.codenavigator.navigation.branches.BranchItem
import no.f12.codenavigator.navigation.branches.BranchPlacer
import no.f12.codenavigator.navigation.branches.CallSite
import no.f12.codenavigator.navigation.branches.FunctionBranches
import no.f12.codenavigator.navigation.branches.throughLambdas
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName

/** What a method does to the outside world, in order: effects, and the lambda levels they run inside. */
sealed interface EffectNode {
    /** A side effect: [call] (the library call) made in [inMethod] at [line]; [detail] e.g. the HTTP path. */
    data class Effect(val kind: String, val call: MethodRef, val inMethod: MethodRef, val line: Int?, val detail: String?) : EffectNode

    /** A lambda passed to [function], called from [inMethod] at [line], with the effects that run inside it. */
    /** Effects that run only under a condition or in a loop (`if (signed)`, `else`, `for (x in xs)`), from the source. */
    data class Condition(val label: String, val line: Int, val children: List<EffectNode>) : EffectNode

    /** [method]'s effects again, already listed above: [nodes] for counting, not printed a second time. */
    data class ShownAbove(val method: MethodRef, val nodes: List<EffectNode>) : EffectNode

    /** A call through an interface or abstract class, followed into one production [implementation]. */
    data class Implementation(val call: MethodRef, val implementation: MethodRef, val note: String, val children: List<EffectNode>) : EffectNode

    data class Level(val function: MethodRef, val inMethod: MethodRef, val line: Int?, val children: List<EffectNode>) : EffectNode {
        /** As written in the source: without the `${'$'}default` bridge or a value-class `-hash` the compiler adds. */
        val name: String get() = function.methodName.removeSuffix("${'$'}default").substringBefore('-')
    }
}

/** A port followed into a production [implementation] that calls libraries with no recognised effect: [calls]. */
data class UnrecognisedPort(val port: MethodRef, val implementation: MethodRef, val calls: List<MethodRef>)

/**
 * [withoutSource]: methods with effects whose branches couldn't be read, so their effects are in bytecode order.
 * [unrecognisedPorts]: likely domain effects (signing, SMS) to declare in cnav-config.json.
 */
data class EffectsResult(
    val root: MethodRef,
    val nodes: List<EffectNode>,
    val sourceFiles: Map<MethodRef, String?>,
    val withoutSource: List<MethodRef> = emptyList(),
    val unrecognisedPorts: List<UnrecognisedPort> = emptyList(),
    /** The work budget ran out: effects past that point are missing. */
    val truncated: Boolean = false,
)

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
    /** Branch outlines of the source (`--branches`' scanner). Null: not scanned, bytecode order without a note. */
    private val functions: List<FunctionBranches>? = null,
) {

    private val files = mutableMapOf<MethodRef, String?>()
    private val withoutSource = linkedSetOf<MethodRef>()
    private val unrecognised = linkedMapOf<MethodRef, UnrecognisedPort>()

    /**
     * A method's effects are the same wherever it is reached from, so each is walked once per walker. Without this,
     * every call through an interface re-walked its implementations, and those theirs: exponential on real code.
     * Keyed with the lambda's line, since that decides which conditions are inside the body.
     */
    private val memo = mutableMapOf<Pair<MethodRef, Int?>, List<EffectNode>>()
    private val implementationsOf = mutableMapOf<ClassName, List<ClassName>>()
    private var budget = MAX_STEPS
    private var truncated = false

    fun walk(root: MethodRef): EffectsResult {
        val nodes = walk(root, null, 0, emptySet())
        return EffectsResult(root, nodes, files.toMap(), withoutSource.toList(), unrecognised.values.toList(), truncated)
    }

    /** Lambdas passed into the function being walked: their effects go where it calls them ([used] once it did). */
    private class Splice(val bodies: List<MethodRef>, val createdAt: Int?) { var used = false }

    /** [createdAt]: for a lambda body, the line its lambda is written on, to tell conditions around it from inside it. */
    private fun walk(method: MethodRef, splice: Splice?, depth: Int, stack: Set<MethodRef>, createdAt: Int? = null): List<EffectNode> {
        if (method in stack || depth > maxDepth) return emptyList()
        // A splice makes the result depend on the caller's lambdas: only walks without one are shared.
        if (splice == null) memo[method to createdAt]?.let { return if (it.isEmpty()) it else listOf(EffectNode.ShownAbove(graph.sourceMethodOf(method), it)) }
        if (--budget < 0) { truncated = true; return emptyList() }
        return walkUncached(method, splice, depth, stack, createdAt).also { if (splice == null) memo[method to createdAt] = it }
    }

    private fun walkUncached(method: MethodRef, splice: Splice?, depth: Int, stack: Set<MethodRef>, createdAt: Int?): List<EffectNode> {
        val inside = stack + method
        val shown = graph.sourceMethodOf(method)
        files[shown] = graph.sourceFileOf(method.className)
        val perCall = mutableListOf<Pair<Int?, List<EffectNode>>>()
        val ordered = calls.of(method)
        for ((index, call) in ordered.withIndex()) {
            val kind = kinds.match(call.callee)
            val nodes: List<EffectNode> = when {
                kind != null -> listOf(EffectNode.Effect(kind.name, call.callee, shown, call.line, detail(kind, ordered, index)))
                call.invokesFunction && splice != null -> {
                    splice.used = true
                    splice.bodies.flatMap { walk(it, null, depth + 1, inside, splice.createdAt) }
                }
                call.lambdaBodies.isNotEmpty() -> {
                    val children = intoFunctionTaking(call, splice, depth, inside)
                    if (children.isEmpty()) emptyList() else listOf(EffectNode.Level(call.callee, shown, call.line, children))
                }
                calls.isAbstract(call.callee.className) -> implementations(call.callee, null, depth, inside)
                else -> projectMethod(call.callee)?.let { walk(it, null, depth + 1, inside) }.orEmpty()
            }
            if (nodes.isNotEmpty()) perCall += call.line to nodes
        }
        return inBranches(method, perCall, hasOwnEffects = ordered.any { kinds.match(it.callee) != null }, createdAt)
    }

    /**
     * A call passing lambdas. A project function (or interface implementation) is walked with the lambdas spliced in
     * where it calls them; one that never does (stores or passes them on) gets them after what's visible. A library
     * function can't be seen into: the lambdas' own effects, with the enclosing [splice] still in reach, since a
     * lambda written here can call the function value this method was given (`withContext { block(tx) }`).
     */
    private fun intoFunctionTaking(call: OrderedCall, splice: Splice?, depth: Int, inside: Set<MethodRef>): List<EffectNode> {
        val own = Splice(call.lambdaBodies, call.line)
        val nodes = when {
            calls.isAbstract(call.callee.className) -> implementations(call.callee, own, depth, inside)
            else -> projectMethod(call.callee)?.let { walk(it, own, depth + 1, inside) }
                ?: return call.lambdaBodies.flatMap { walk(it, splice, depth + 1, inside, call.line) }
        }
        return if (own.used) nodes else nodes + call.lambdaBodies.flatMap { walk(it, null, depth + 1, inside, call.line) }
    }

    /**
     * Nests each call's effects under the branches its line is in, from the source. In a lambda body, the branches
     * around the whole lambda are left out: they are already around its level.
     */
    private fun inBranches(method: MethodRef, perCall: List<Pair<Int?, List<EffectNode>>>, hasOwnEffects: Boolean, createdAt: Int?): List<EffectNode> {
        if (perCall.isEmpty()) return emptyList()
        if (functions == null) return perCall.flatMap { it.second }
        val firstLine = perCall.firstNotNullOfOrNull { it.first }
        val function = BranchPlacer.functionFor(method, firstLine, functions)
        if (function == null) {
            if (hasOwnEffects) withoutSource += graph.sourceMethodOf(method)
            return perCall.flatMap { it.second }
        }
        val chainOf = chains(function.body)
        val raw = perCall.map { (line, nodes) -> (line?.let { chainOf[it] }.orEmpty()) to nodes }
        // A lambda body: the conditions that start before the lambda is written are around its level already.
        val relative = if (createdAt != null) raw.map { (chain, nodes) -> chain.dropWhile { it.line < createdAt } to nodes } else raw
        return nest(relative)
    }

    /** For each line with a call: the branches around it, outermost first. */
    private fun chains(items: List<BranchItem>, around: List<Branch> = emptyList(), into: MutableMap<Int, List<Branch>> = mutableMapOf()): Map<Int, List<Branch>> {
        for (item in items.throughLambdas()) when (item) {
            is CallSite -> into.putIfAbsent(item.line, around)
            is Branch -> chains(item.children, around + item, into)
            else -> {}
        }
        return into
    }

    private fun nest(items: List<Pair<List<Branch>, List<EffectNode>>>): List<EffectNode> {
        val out = mutableListOf<EffectNode>()
        var i = 0
        while (i < items.size) {
            val (chain, nodes) = items[i]
            if (chain.isEmpty()) { out += nodes; i++; continue }
            val head = chain.first()
            var j = i
            while (j < items.size && items[j].first.firstOrNull() == head) j++
            out += EffectNode.Condition(head.label, head.line, nest(items.subList(i, j).map { it.first.drop(1) to it.second }))
            i = j
        }
        return out
    }

    /**
     * A call on an interface or abstract class: each production implementation, as an alternative. Test
     * implementations (fakes) are counted in the note but not followed: their effects never happen in production.
     */
    private fun implementations(call: MethodRef, splice: Splice?, depth: Int, inside: Set<MethodRef>): List<EffectNode> {
        val all = implementationsOf.getOrPut(call.className) {
            graph.projectClasses().filter { cls -> !calls.isAbstract(cls) && call.className in graph.allSupertypesOf(cls) }.sortedBy { it.value }
        }.filter { call.methodName in graph.declaredMethodsOf(it) }
        val production = all.filter { graph.sourceSetOf(it) != no.f12.codenavigator.navigation.types.SourceSet.TEST }
        val tests = all.size - production.size
        val note = when {
            production.size == 1 && tests == 0 -> "the only implementation"
            production.size == 1 && tests == 1 -> "1 of 2 implementations; the other is in tests"
            production.size == 1 -> "1 of ${all.size} implementations; the others are in tests"
            tests == 0 -> "1 of ${all.size} implementations"
            else -> "1 of ${all.size} implementations; ${production.size} in production, $tests in tests"
        }
        return production.mapNotNull { impl ->
            val implementation = MethodRef(impl, call.methodName)
            val children = walk(implementation, splice, depth + 1, inside)
            if (children.isEmpty()) {
                externalCalls(implementation).takeIf { it.isNotEmpty() }?.let { unrecognised.putIfAbsent(implementation, UnrecognisedPort(call, implementation, it)) }
                null
            } else EffectNode.Implementation(call, implementation, note, children)
        }
    }

    /** Everything recognised, reads included: a port that only reads is not a missed effect. */
    private val allKinds = EffectKinds(EffectKinds.builtIn(includeReads = true).kinds + kinds.kinds)

    /** Library calls a method makes (through project methods and lambdas) that are neither a known kind nor plumbing. */
    private fun externalCalls(method: MethodRef): List<MethodRef> {
        val found = linkedSetOf<MethodRef>()
        val seen = mutableSetOf<MethodRef>()
        fun visit(m: MethodRef, depth: Int) {
            if (!seen.add(m) || depth > 4) return
            for (call in calls.of(m)) {
                call.lambdaBodies.forEach { visit(it, depth + 1) }
                val target = projectMethod(call.callee)
                when {
                    target != null -> visit(target, depth + 1)
                    call.callee.className in graph.projectClasses() -> {}
                    allKinds.match(call.callee) != null -> {}
                    PLUMBING.any { call.callee.className.value.startsWith(it) } -> {}
                    call.callee.methodName == "<init>" -> {}
                    else -> found += call.callee
                }
            }
        }
        visit(method, 0)
        return found.toList()
    }

    private companion object {
        /** Method walks per run before giving up: far above what a real use case needs once results are shared. */
        const val MAX_STEPS = 200_000

        /** Language, collections, logging, serialisation, database plumbing: never an effect on their own. */
        val PLUMBING = listOf(
            "java.lang.", "java.util.", "java.time.", "java.math.", "java.io.", "java.nio.", "java.text.",
            "kotlin.", "kotlinx.coroutines.", "kotlinx.serialization.", "org.slf4j.", "io.github.oshai.", "mu.",
            "org.apache.logging.", "ch.qos.logback.", "com.fasterxml.jackson.", "io.ktor.server.", "io.ktor.http.",
            // Database libraries: their effects are matched first (as kinds); the rest is statements and result rows.
            "java.sql.", "javax.sql.", "org.jetbrains.exposed.", "com.zaxxer.hikari.",
        )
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
