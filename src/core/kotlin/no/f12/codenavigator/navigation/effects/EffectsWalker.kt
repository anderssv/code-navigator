package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.branches.Branch
import no.f12.codenavigator.navigation.branches.BranchItem
import no.f12.codenavigator.navigation.branches.BranchPlacer
import no.f12.codenavigator.navigation.branches.CallSite
import no.f12.codenavigator.navigation.branches.FunctionBranches
import no.f12.codenavigator.navigation.branches.BranchKind
import no.f12.codenavigator.navigation.branches.LambdaBody
import no.f12.codenavigator.navigation.branches.exits
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName

/** What a method does to the outside world, in order: effects, and the lambda levels they run inside. */
sealed interface EffectNode {
    /** A side effect: [call] (the library call) made in [inMethod] at [line]; [detail] e.g. the HTTP path. */
    data class Effect(val kind: String, val call: MethodRef, val inMethod: MethodRef, val line: Int?, val detail: String?) : EffectNode

    /** A lambda passed to [function], called from [inMethod] at [line], with the effects that run inside it. */
    /** Effects that run only under a condition or in a loop (`if (signed)`, `else`, `for (x in xs)`), from the source. */
    data class Condition(val label: String, val line: Int, val children: List<EffectNode>, val origin: Origin? = null) : EffectNode

    /**
     * Where a condition comes from. [choiceLabel] at [choiceLine]: the choice it belongs to, the same for `if`, its
     * `else` and the code that runs only because neither left the function.
     */
    data class Origin(val method: MethodRef, val kind: BranchKind, val choiceLabel: String, val choiceLine: Int)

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

/** [inMethod] calls [library], which does I/O but has no effect rule: [calls]. */
data class LibraryCalls(val library: String, val inMethod: MethodRef, val calls: List<MethodRef>)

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
    /** Calls below the depth limit were not followed: effects there are missing. */
    val cutAtDepth: Boolean = false,
    val librariesWithoutRule: List<LibraryCalls> = emptyList(),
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
    /** Also put code after an early return under a condition ("after if (!ok)"), for readers that count choices. */
    private val guards: Boolean = false,
) {

    private val files = mutableMapOf<MethodRef, String?>()
    private val withoutSource = linkedSetOf<MethodRef>()
    private val unrecognised = linkedMapOf<MethodRef, UnrecognisedPort>()
    private val libraries = linkedMapOf<Pair<String, MethodRef>, MutableSet<MethodRef>>()

    /**
     * A method's effects are the same wherever it is reached from, so each is walked once per walker. Without this,
     * every call through an interface re-walked its implementations, and those theirs: exponential on real code.
     * Keyed with the lambda's line, since that decides which conditions are inside the body.
     */
    private val memo = mutableMapOf<Triple<MethodRef, String?, Int?>, List<EffectNode>>()
    private val implementationsOf = mutableMapOf<ClassName, List<ClassName>>()
    private var budget = MAX_STEPS
    private var truncated = false
    private var cutAtDepth = false

    /** Methods whose walk was cut below: "no effects" there is not known, so they are never called unrecognised. */
    private val cut = mutableSetOf<MethodRef>()
    private var cuts = 0

    /** [createdAt]: for the body of a lambda, the line of the call it is passed to. */
    fun walk(root: MethodRef, createdAt: Int? = null): EffectsResult {
        val nodes = walk(root, null, null, 0, emptySet(), createdAt)
        return EffectsResult(root, nodes, files.toMap(), withoutSource.toList(), unrecognised.values.toList(), truncated, cutAtDepth,
            libraries.map { (key, calls) -> LibraryCalls(key.first, key.second, calls.toList()) })
    }

    /** Lambdas passed into the function being walked: their effects go where it calls them ([used] once it did). */
    /** A method being walked: its [descriptor] (null when unknown) tells overloads of one name apart. */
    private data class Key(val method: MethodRef, val descriptor: String?)

    private class Splice(val bodies: List<MethodRef>, val createdAt: Int?) { var used = false }

    /** [createdAt]: for a lambda body, the line its lambda is written on, to tell conditions around it from inside it. */
    private fun walk(method: MethodRef, descriptor: String?, splice: Splice?, depth: Int, stack: Set<Key>, createdAt: Int? = null): List<EffectNode> {
        if (Key(method, descriptor) in stack) return emptyList()
        if (depth > maxDepth) { if (calls.of(method, descriptor).isNotEmpty()) { cutAtDepth = true; cuts++; cut += method }; return emptyList() }
        // A splice makes the result depend on the caller's lambdas: only walks without one are shared.
        if (splice == null) memo[Triple(method, descriptor, createdAt)]?.let { if (method in cut) cuts++; return if (it.isEmpty()) it else listOf(EffectNode.ShownAbove(graph.sourceMethodOf(method), it)) }
        if (--budget < 0) { truncated = true; return emptyList() }
        val before = cuts
        return walkUncached(method, descriptor, splice, depth, stack, createdAt).also { if (cuts > before) cut += method; if (splice == null) memo[Triple(method, descriptor, createdAt)] = it }
    }

    private fun walkUncached(method: MethodRef, descriptor: String?, splice: Splice?, depth: Int, stack: Set<Key>, createdAt: Int?): List<EffectNode> {
        val inside = stack + Key(method, descriptor)
        val shown = graph.sourceMethodOf(method)
        files[shown] = graph.sourceFileOf(method.className)
        val perCall = mutableListOf<Placed>()
        val ordered = calls.of(method, descriptor)
        for ((index, call) in ordered.withIndex()) {
            val kind = kindOf(call)
            val nodes: List<EffectNode> = when {
                kind != null -> listOf(EffectNode.Effect(kind.name, call.callee, shown, call.line, detail(kind, ordered, index)))
                call.invokesFunction && splice != null -> {
                    splice.used = true
                    splice.bodies.flatMap { walk(it, null, null, depth + 1, inside, splice.createdAt) }
                }
                call.lambdaBodies.isNotEmpty() -> {
                    val children = intoFunctionTaking(call, splice, depth, inside)
                    if (children.isEmpty()) emptyList() else listOf(EffectNode.Level(call.callee, shown, call.line, children))
                }
                calls.isAbstract(call.callee.className) -> implementations(call.callee, call.descriptor, null, depth, inside)
                else -> projectMethod(call.callee)?.let { target ->
                    walk(target, call.descriptor, null, depth + 1, inside).also { if (it.isEmpty() && inside.none { k -> k.method == target }) noteConcrete(target, call) }
                }.orEmpty()
            }
            if (kind == null) noteLibrary(shown, call.callee)
            if (nodes.isNotEmpty()) perCall += Placed(call.line, call.callee.methodName, nodes)
        }
        return inBranches(method, perCall, hasOwnEffects = ordered.any { kindOf(it) != null }, createdAt)
    }

    /**
     * A call on a project type is a library's when the project only inherits the method (`OrderRepository.save`) or
     * redeclares it without a body (`findByName` in a repository interface).
     */
    private fun kindOf(call: OrderedCall): EffectKind? = kindOf(kinds, call)

    private fun kindOf(among: EffectKinds, call: OrderedCall): EffectKind? {
        val callee = call.callee
        among.match(callee)?.let { return it }
        if (callee.className !in graph.projectClasses()) return null
        val hasBody = projectMethod(callee)?.let { calls.of(it).isNotEmpty() || !calls.isAbstract(it.className) } ?: false
        if (hasBody) return null
        return graph.allSupertypesOf(callee.className).filter { it !in graph.projectClasses() }.firstNotNullOfOrNull { among.match(MethodRef(it, callee.methodName)) }
    }

    private fun noteLibrary(method: MethodRef, callee: MethodRef) {
        val library = LibrariesWithoutRule.nameOf(callee) ?: return
        if (callee.methodName == "<init>" || allKinds.match(callee) != null || LibrariesWithoutRule.PREFIXES.any { it.value == library && kinds.declares(it.key) }) return
        libraries.getOrPut(library to method) { linkedSetOf() } += callee
    }

    /**
     * A call passing lambdas. A project function (or interface implementation) is walked with the lambdas spliced in
     * where it calls them; one that never does (stores or passes them on) gets them after what's visible. A library
     * function can't be seen into: the lambdas' own effects, with the enclosing [splice] still in reach, since a
     * lambda written here can call the function value this method was given (`withContext { block(tx) }`).
     */
    private fun intoFunctionTaking(call: OrderedCall, splice: Splice?, depth: Int, inside: Set<Key>): List<EffectNode> {
        val own = Splice(call.lambdaBodies, call.line)
        val nodes = when {
            calls.isAbstract(call.callee.className) -> implementations(call.callee, call.descriptor, own, depth, inside)
            else -> projectMethod(call.callee)?.let { walk(it, call.descriptor, own, depth + 1, inside) }
                ?: return call.lambdaBodies.flatMap { walk(it, null, splice, depth + 1, inside, call.line) }
        }
        return if (own.used) nodes else nodes + call.lambdaBodies.flatMap { walk(it, null, null, depth + 1, inside, call.line) }
    }

    /**
     * Nests each call's effects under the branches its line is in, from the source. In a lambda body, the branches
     * around the whole lambda are left out: they are already around its level.
     */
    /** A call that has effects: its [name] and [line] place it in the source. */
    private class Placed(val line: Int?, val name: String, val nodes: List<EffectNode>)

    private fun inBranches(method: MethodRef, perCall: List<Placed>, hasOwnEffects: Boolean, createdAt: Int?): List<EffectNode> {
        if (perCall.isEmpty()) return emptyList()
        if (functions == null) return perCall.flatMap { it.nodes }
        val firstLine = perCall.firstNotNullOfOrNull { it.line }
        val function = BranchPlacer.functionFor(method, firstLine, functions)
        if (function == null) {
            if (hasOwnEffects) withoutSource += graph.sourceMethodOf(method)
            return perCall.flatMap { it.nodes }
        }
        val sitesOn = chains(function.body)
        // Several calls on one line (`if (a) f() else g()`): the n-th call of a name is the n-th site of that name.
        val taken = mutableMapOf<Pair<Int, String>, Int>()
        val raw = perCall.map { call ->
            val sites = call.line?.let { sitesOn[it] }.orEmpty()
            val chain = call.line?.let { line ->
                val base = call.name.substringBefore('-')
                val matching = sites.filter { it.first == base || it.first == call.name }
                val n = taken.merge(line to base, 1, Int::plus)!! - 1
                (matching.getOrNull(n) ?: matching.lastOrNull() ?: sites.firstOrNull())?.second
            }.orEmpty()
            chain to call.nodes
        }
        // A lambda body: the conditions that start before the lambda is written are around its level already.
        val relative = if (createdAt != null) raw.map { (chain, nodes) -> chain.dropWhile { it.branch.line < createdAt } to nodes } else raw
        return nest(relative, graph.sourceMethodOf(method))
    }

    /** One branch around a call, in the choice that starts with [choice]. [guard]: the code after a branch that left. */
    private data class Step(val branch: Branch, val choice: Branch, val guard: Boolean = false)

    /** For each line with a call: its call sites in source order, with the branches around each, outermost first. */
    private fun chains(items: List<BranchItem>, around: List<Step> = emptyList(), into: MutableMap<Int, MutableList<Pair<String, List<Step>>>> = mutableMapOf()): Map<Int, List<Pair<String, List<Step>>>> {
        var here = around
        var choice: Branch? = null
        for (item in items) when (item) {
            is CallSite -> into.getOrPut(item.line) { mutableListOf() } += item.name to here
            // What leaves a lambda doesn't leave the code around it: guards inside stay inside.
            is LambdaBody -> chains(item.children, here, into)
            is Branch -> {
                val continues = item.kind == BranchKind.ELSE || item.label.startsWith("else if")
                val first = choice.takeIf { continues } ?: item
                choice = first
                val arms = if (continues) here.dropLastWhile { it.guard && it.choice === first } else here
                chains(item.children, arms + Step(item, first), into)
                if (guards && item.exits()) here = here + Step(Branch(item.kind, "after ${item.label}", item.line, emptyList()), first, guard = true)
            }
            else -> {}
        }
        return into
    }

    private fun nest(items: List<Pair<List<Step>, List<EffectNode>>>, method: MethodRef): List<EffectNode> {
        val out = mutableListOf<EffectNode>()
        var i = 0
        while (i < items.size) {
            val (chain, nodes) = items[i]
            if (chain.isEmpty()) { out += nodes; i++; continue }
            val head = chain.first()
            var j = i
            while (j < items.size && items[j].first.firstOrNull() == head) j++
            out += EffectNode.Condition(
                head.branch.label, head.branch.line, nest(items.subList(i, j).map { it.first.drop(1) to it.second }, method),
                EffectNode.Origin(method, head.branch.kind, head.choice.label, head.choice.line),
            )
            i = j
        }
        return out
    }

    /**
     * A call on an interface or abstract class: each production implementation, as an alternative. Test
     * implementations (fakes) are counted in the note but not followed: their effects never happen in production.
     */
    private fun implementations(call: MethodRef, descriptor: String, splice: Splice?, depth: Int, inside: Set<Key>): List<EffectNode> {
        val all = concreteSubtypes(call.className).filter { call.methodName in graph.declaredMethodsOf(it) }
        val production = all.filter { graph.sourceSetOf(it) != no.f12.codenavigator.navigation.types.SourceSet.TEST }
        val tests = all.size - production.size
        val note = when {
            production.size == 1 && tests == 0 -> "the only implementation"
            production.size == 1 && tests == 1 -> "1 of 2 implementations; the other is in tests"
            production.size == 1 -> "1 of ${all.size} implementations; the others are in tests"
            tests == 0 -> "1 of ${all.size} implementations"
            else -> "1 of ${all.size} implementations; ${production.size} in production, $tests in tests"
        }
        return inheritedBody(call, descriptor, splice, depth, inside, overriding = production) + production.mapNotNull { impl ->
            val implementation = MethodRef(impl, call.methodName)
            val children = walk(implementation, descriptor, splice, depth + 1, inside)
            if (children.isEmpty()) {
                if (implementation !in cut && inside.none { it.method == implementation }) externalCalls(implementation, descriptor).takeIf { it.isNotEmpty() }?.let { unrecognised.putIfAbsent(implementation, UnrecognisedPort(call, implementation, it)) }
                null
            } else EffectNode.Implementation(call, implementation, note, children)
        }
    }

    private fun concreteSubtypes(cls: ClassName): List<ClassName> = implementationsOf.getOrPut(cls) {
        graph.projectClasses().filter { !calls.isAbstract(it) && cls in graph.allSupertypesOf(it) }.sortedBy { it.value }
    }

    /** What an abstract class itself does in [call], unless every production implementation replaces it. */
    private fun inheritedBody(call: MethodRef, descriptor: String, splice: Splice?, depth: Int, inside: Set<Key>, overriding: List<ClassName>): List<EffectNode> {
        val body = projectMethod(call)?.takeIf { calls.of(it, descriptor).isNotEmpty() } ?: return emptyList()
        val concrete = concreteSubtypes(call.className).filter { graph.sourceSetOf(it) != no.f12.codenavigator.navigation.types.SourceSet.TEST }
        if (concrete.isNotEmpty() && overriding.containsAll(concrete)) return emptyList()
        return walk(body, descriptor, splice, depth + 1, inside)
    }

    /**
     * A project class (not a port) whose method has no recognised effect but calls a client-like library class
     * (`…Client`, `…Sender`, `…Connection`): likely an effect cnav doesn't know, such as an SFTP upload.
     */
    private fun noteConcrete(target: MethodRef, call: OrderedCall) {
        if (target in unrecognised || target in cut || graph.sourceSetOf(target.className) == no.f12.codenavigator.navigation.types.SourceSet.TEST) return
        externalCalls(target, call.descriptor).takeIf { found -> found.any { clientLike(it) } }
            ?.let { unrecognised.putIfAbsent(target, UnrecognisedPort(target, target, it)) }
    }

    private fun clientLike(call: MethodRef): Boolean = CLIENT_LIKE.containsMatchIn(call.className.value.substringAfterLast('.'))

    /** Everything recognised, reads included: a port that only reads is not a missed effect. */
    private val allKinds = EffectKinds(EffectKinds.builtIn(includeReads = true).kinds + kinds.kinds)

    /**
     * Library calls a method makes (through project methods and lambdas) that are neither a known kind nor plumbing.
     */
    private fun externalCalls(method: MethodRef, descriptor: String?): List<MethodRef> {
        val found = linkedSetOf<MethodRef>()
        val seen = mutableSetOf<Key>()
        fun visit(m: MethodRef, d: String?, depth: Int) {
            if (!seen.add(Key(m, d)) || depth > 4) return
            for (call in calls.of(m, d)) {
                call.lambdaBodies.forEach { visit(it, null, depth + 1) }
                val target = projectMethod(call.callee)
                when {
                    target != null -> visit(target, call.descriptor, depth + 1)
                    kindOf(allKinds, call) != null || LibrariesWithoutRule.nameOf(call.callee) != null -> {}
                    call.callee.className in graph.projectClasses() -> {}
                    PLUMBING.any { call.callee.className.value.startsWith(it) } -> {}
                    call.callee.methodName == "<init>" -> {}
                    else -> found += call.callee
                }
            }
        }
        visit(method, descriptor, 0)
        // What matters first: a call on a client, not a getter on a value (`getTokenSync`, not `getExpiresAt`).
        fun score(c: MethodRef) = (if (clientLike(c)) 2 else 0) + (if (ACCESSOR_LIKE.containsMatchIn(c.methodName)) 0 else 1)
        return found.sortedByDescending(::score)
    }

    private companion object {
        /** Method walks per run before giving up: far above what a real use case needs once results are shared. */
        const val MAX_STEPS = 200_000

        val CLIENT_LIKE = Regex("(Client|Sender|Publisher|Gateway|Credential|Credentials|Template|Connection|Channel|Transport|Uploader)$")
        val ACCESSOR_LIKE = Regex("^(get|set|is|add|with|to|as)[A-Z]|^<")

        /** Language, collections, logging, serialisation, database plumbing: never an effect on their own. */
        val PLUMBING = listOf(
            "java.lang.", "java.util.", "java.time.", "java.math.", "java.io.", "java.nio.", "java.text.",
            "kotlin.", "kotlinx.coroutines.", "kotlinx.serialization.", "org.slf4j.", "io.github.oshai.", "mu.",
            "org.apache.logging.", "ch.qos.logback.", "net.logstash.", "reactor.core.", "com.fasterxml.jackson.", "io.ktor.server.", "io.ktor.http.",
            "io.micrometer.", "io.opentelemetry.",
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
