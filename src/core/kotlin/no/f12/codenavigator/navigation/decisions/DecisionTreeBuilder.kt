package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.navigation.branches.Branch
import no.f12.codenavigator.navigation.branches.BranchItem
import no.f12.codenavigator.navigation.branches.BranchKind
import no.f12.codenavigator.navigation.branches.BranchPlacer
import no.f12.codenavigator.navigation.branches.CallSite
import no.f12.codenavigator.navigation.branches.Condition
import no.f12.codenavigator.navigation.branches.ConditionKind
import no.f12.codenavigator.navigation.branches.Exit
import no.f12.codenavigator.navigation.branches.ExitKind
import no.f12.codenavigator.navigation.branches.FunctionBranches
import no.f12.codenavigator.navigation.branches.LambdaBody
import no.f12.codenavigator.navigation.effects.OrderedCall
import no.f12.codenavigator.navigation.effects.OrderedCalls
import no.f12.codenavigator.navigation.ktor.Endpoint
import no.f12.codenavigator.navigation.ktor.KtorRoutes
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import kotlin.math.abs

data class RouteHandler(val lambda: LambdaBody, val endpoints: List<Endpoint>)

/**
 * Walks an entry point's source outline, lambdas included, and finds the compiled call behind each call written
 * there by name and line. Keeps the choices and the calls that cross a ring, and collapses everything else.
 */
class DecisionTreeBuilder(
    private val graph: CallGraph,
    private val calls: OrderedCalls,
    private val functions: List<FunctionBranches>,
    private val rings: Rings,
    private val maxDepth: Int = 10,
    private val routes: KtorRoutes? = null,
) {
    private val bodiesOf: Map<MethodRef, List<MethodRef>> = calls.methods().groupBy(graph::sourceMethodOf)
    private val callsOf: Map<MethodRef, List<OrderedCall>> = bodiesOf.mapValues { (_, bodies) -> bodies.flatMap(calls::of) }

    private val shown = mutableSetOf<Pair<MethodRef, Boolean>>()

    /** Followed in full without finding anything to show, so not walked again. */
    private val quiet = mutableSetOf<MethodRef>()
    private var recursions = 0
    private var budget = MAX_STEPS

    fun tree(root: MethodRef): List<DecisionNode> {
        shown.clear()
        return Walk(root, 0, emptySet(), inbound = rings.isOutermost(root.className)).run()
    }

    /** The tree of one lambda written in [method], e.g. a route's handler. */
    fun tree(method: MethodRef, lambda: LambdaBody): List<DecisionNode> {
        shown.clear()
        return Walk(method, 0, emptySet(), inbound = rings.isOutermost(method.className)).run(lambda)
    }

    /** The route handlers written in [method], each with the endpoints it answers. */
    fun handlersIn(method: MethodRef): List<RouteHandler> = handlers.getOrPut(method) { findHandlers(method) }

    private val handlers = mutableMapOf<MethodRef, List<RouteHandler>>()

    private fun findHandlers(method: MethodRef): List<RouteHandler> {
        if (routes == null || routes.isEmpty) return emptyList()
        val endpointsAt = bodiesOf[method].orEmpty().flatMap { body ->
            val endpoints = routes.endpointsOf(body)
            calls.of(body).mapNotNull { it.line }.distinct().map { it to endpoints }
        }
        fun handlers(items: List<BranchItem>): List<RouteHandler> = items.flatMapIndexed { i, item ->
            when (item) {
                is LambdaBody -> {
                    val verb = (items.getOrNull(i - 1) as? CallSite)?.name in HTTP_VERBS
                    val endpoints = if (verb) endpointsAt.filter { it.first in item.line..item.endLine }.flatMap { it.second }.distinct() else emptyList()
                    if (endpoints.isEmpty()) handlers(item.children) else listOf(RouteHandler(item, endpoints))
                }
                is Branch -> handlers(item.children)
                else -> emptyList()
            }
        }
        return outlinesOf(method).flatMap { handlers(it.body) }
    }

    /** File names of everything [roots] reach without going through a port: the sources to scan for branches. */
    fun sourceFilesFrom(roots: List<MethodRef>): Set<String> {
        return reachableFrom(roots).map { graph.sourceFileOf(it.className) }.toSet()
    }

    /** The functions [method] reaches that register routes, itself included. */
    fun registrarsFrom(method: MethodRef): List<MethodRef> =
        if (routes == null || routes.isEmpty) emptyList() else reachableFrom(listOf(method)).filter { handlersIn(it).isNotEmpty() }

    private fun reachableFrom(roots: List<MethodRef>): Set<MethodRef> {
        val seen = roots.toMutableSet()
        val queue = ArrayDeque(roots)
        while (queue.isNotEmpty()) {
            val method = queue.removeFirst()
            val next = callsOf[method].orEmpty().flatMap { call -> call.lambdaBodies.map(graph::sourceMethodOf) + written(call.callee) }
                .mapNotNull(::projectMethod)
                .filter { it.className !in rings.ports }
                .flatMap { if (calls.isAbstract(it.className)) implementations(it) + it else listOf(it) }
            next.filter(seen::add).forEach(queue::addLast)
        }
        return seen
    }

    private fun outlinesOf(method: MethodRef): List<FunctionBranches> {
        val name = BranchPlacer.sourceName(method.methodName)
        return functions.filter { it.className == method.className.value && it.name == name }
    }

    /** [inbound]: still in the outermost ring on the way in. An outer class the core calls has its own technical choices. */
    private inner class Walk(private val method: MethodRef, private val depth: Int, private val stack: Set<MethodRef>, private val inbound: Boolean) {
        private val pool = callsOf[method].orEmpty()
        private val unclaimed = pool.toMutableList()
        private var calledIn = false

        fun run(): List<DecisionNode> {
            val placed = outlinesOf(method).flatMap { place(it.body, insideChoice = false) }
            val registered = handlersIn(method).map { it.lambda }
            return placed + branchNotKnown(unclaimed.filter { call -> registered.none { call.line in it.line..it.endLine } })
        }

        fun run(lambda: LambdaBody): List<DecisionNode> {
            val placed = place(lambda.children, insideChoice = false)
            return placed + branchNotKnown(unclaimed.filter { it.line in lambda.line..lambda.endLine })
        }

        private fun place(items: List<BranchItem>, insideChoice: Boolean): List<DecisionNode> {
            val out = mutableListOf<DecisionNode>()
            var i = 0
            while (i < items.size) {
                when (val item = items[i]) {
                    is CallSite -> claim(item)?.let { call -> if (!item.property) node(call.callee, item.line)?.let { out += it; calledIn = calledIn || callsIn(it) } }
                    is LambdaBody -> if (handlersIn(method).none { it.lambda == item }) out += place(item.children, insideChoice)
                    is Exit -> if (insideChoice || item.kind == ExitKind.THROW) out += DecisionNode.Exit(item.text, item.line)
                    is Branch -> {
                        val arms = armsFrom(items, i)
                        val calledInBefore = calledIn
                        val choices = choices(arms)
                        i += arms.size
                        val leaves = arms.any(::exits)
                        val rest = if (leaves) place(items.drop(i), insideChoice) else emptyList()
                        out += marked(choices, arms, rest, calledInBefore)
                        if (rest.isNotEmpty()) out += DecisionNode.Otherwise(rest)
                        if (leaves) return out
                        continue
                    }
                }
                i++
            }
            return out
        }

        private fun choices(arms: List<Branch>): List<DecisionNode.Choice> =
            arms.map { it to DecisionNode.Choice(it.label, it.line, place(it.children, insideChoice = true)) }
                .filter { (arm, choice) -> arm.kind in DECISIONS || choice.children.isNotEmpty() }
                .map { it.second }

        private fun marked(choices: List<DecisionNode.Choice>, arms: List<Branch>, rest: List<DecisionNode>, calledInBefore: Boolean): List<DecisionNode.Choice> {
            val condition = arms.mapNotNull { it.condition }.maxByOrNull { resolve(it, method).kind }?.let { resolve(it, method).kind }
            if (choices.isEmpty() || condition == null) return choices
            val candidate = candidate(condition, choices.any(::callsIn), rest.any(::callsIn), calledInBefore).takeIf { inbound }
            return listOf(choices.first().copy(condition = condition, candidate = candidate, sourceFile = graph.sourceFileOf(method.className))) + choices.drop(1)
        }

        private fun claim(site: CallSite): OrderedCall? {
            val named = pool.filter { BranchPlacer.matches(site, written(it.callee)) }
            val call = named.firstOrNull { it.line == site.line && unclaimed.any { left -> left === it } }
                ?: named.minByOrNull { abs((it.line ?: 0) - site.line) }
                ?: return null
            unclaimed.removeAll { it === call }
            return call
        }

        private fun branchNotKnown(left: List<OrderedCall>): List<DecisionNode> {
            val claimed = pool.filter { call -> unclaimed.none { it === call } }.map { written(it.callee) }.toSet()
            val references = left.flatMap { it.lambdaBodies }.filter { graph.sourceMethodOf(it) != method }
            val nodes = (left.map { it.callee } + references)
                .map(::written).distinct()
                .filter { it !in claimed && it != method && !isPlumbing(it) }
                .mapNotNull { node(it, line = null) }
            return if (nodes.isEmpty()) emptyList() else listOf(DecisionNode.BranchNotKnown(nodes))
        }

        private fun node(callee: MethodRef, line: Int?): DecisionNode.Call? {
            val target = projectMethod(written(callee)) ?: return null
            if (target.methodName.startsWith("<")) return null
            val direction = rings.direction(method.className, target.className)
            val call = DecisionNode.Call(direction, target, rings.ringOf[target.className], line)
            if (direction == Direction.PORT) return call.copy(implementations = implementations(target).map { it.className })

            val followed = follow(call)
            if (followed.children.isNotEmpty()) shown += target to staysInbound(target)
            val saysSomething = followed.children.isNotEmpty() || followed.cut != null
            val technical = rings.isOutermost(target.className) && followed.cut == CutReason.RECURSIVE
            return followed.takeIf { direction != Direction.INSIDE || (saysSomething && !technical) }
        }

        private fun staysInbound(target: MethodRef) = inbound && rings.isOutermost(target.className)

        private fun follow(call: DecisionNode.Call): DecisionNode.Call {
            val target = call.callee
            return when {
                target == method || target in stack -> call.copy(cut = CutReason.RECURSIVE).also { recursions++ }
                target to staysInbound(target) in shown -> call.copy(cut = CutReason.SHOWN_ABOVE)
                target in quiet -> call
                depth >= maxDepth -> call.copy(cut = CutReason.DEPTH_LIMIT)
                --budget < 0 -> call.copy(cut = CutReason.WORK_LIMIT)
                else -> {
                    val recursionsBefore = recursions
                    val inside = stack + method
                    val found = Walk(target, depth + 1, inside, staysInbound(target)).run() + behind(target, inside + target)
                    val children = if (rings.isOutermost(target.className) && found.none(::crosses)) emptyList() else found
                    if (children.isEmpty() && whyEmpty(target) == null && recursions == recursionsBefore) quiet += target
                    call.copy(children = children, cut = whyEmpty(target).takeIf { children.isEmpty() })
                }
            }
        }

        private fun behind(target: MethodRef, inside: Set<MethodRef>): List<DecisionNode> {
            if (!calls.isAbstract(target.className)) return emptyList()
            val trees = implementations(target).filter { it !in inside }.map { it to Walk(it, depth + 1, inside, staysInbound(it)).run() }.filter { it.second.isNotEmpty() }
            return trees.singleOrNull()?.second
                ?: trees.map { (impl, nodes) -> DecisionNode.Call(Direction.INSIDE, impl, rings.ringOf[impl.className], null, nodes) }
        }
    }

    /**
     * [restCallsIn]: what runs when a guard let the call through. A gate that stops or carries on is too common to
     * mention unless it works something out itself.
     */
    private fun candidate(condition: ConditionKind, armsCallIn: Boolean, restCallsIn: Boolean, calledInBefore: Boolean): Candidate? = when (condition) {
        ConditionKind.WORKS_OUT -> if (armsCallIn || restCallsIn) Candidate.LEAKED_DECISION else Candidate.HIDDEN_RULE
        ConditionKind.UNKNOWN -> Candidate.UNTRACED.takeIf { armsCallIn }
        ConditionKind.READS_ANSWER -> Candidate.SANDWICH.takeIf { calledInBefore && armsCallIn }
    }

    /** An answer from a helper in the outermost ring is only as good as what the helper does to get it. */
    private fun resolve(condition: Condition, method: MethodRef, seen: Set<MethodRef> = emptySet()): Condition {
        val helpers = callsOf[method].orEmpty()
            .filter { BranchPlacer.sourceName(written(it.callee).methodName) in condition.answeredBy }
            .mapNotNull { projectMethod(written(it.callee)) }
            .filter { rings.isOutermost(it.className) && it !in seen }.distinct()
        val results = helpers.map { helper ->
            outlinesOf(helper).singleOrNull()?.result?.let { resolve(it, helper, seen + helper) } ?: Condition(ConditionKind.UNKNOWN)
        }
        return (results + condition).maxBy { it.kind }
    }

    private fun callsIn(node: DecisionNode): Boolean = when (node) {
        is DecisionNode.Call -> node.direction == Direction.IN || node.direction == Direction.PORT ||
            (rings.isOutermost(node.callee.className) && node.cut == CutReason.SHOWN_ABOVE) || node.children.any(::callsIn)
        is DecisionNode.Choice -> node.children.any(::callsIn)
        is DecisionNode.Otherwise -> node.children.any(::callsIn)
        is DecisionNode.BranchNotKnown -> node.calls.any(::callsIn)
        is DecisionNode.Exit -> false
    }

    private fun whyEmpty(target: MethodRef): CutReason? = when {
        calls.isAbstract(target.className) && callsOf[target].isNullOrEmpty() && implementations(target).isEmpty() -> CutReason.NO_IMPLEMENTATION
        !isPlumbing(target) && graph.sourceFileOf(target.className).endsWith(".java") -> CutReason.NO_SOURCE
        else -> null
    }

    private fun crosses(node: DecisionNode): Boolean = when (node) {
        is DecisionNode.Call -> node.direction != Direction.INSIDE || (node.cut != null && node.cut != CutReason.RECURSIVE) || node.children.any(::crosses)
        is DecisionNode.Choice -> node.children.any(::crosses)
        is DecisionNode.Otherwise -> node.children.any(::crosses)
        is DecisionNode.BranchNotKnown -> node.calls.any(::crosses)
        is DecisionNode.Exit -> false
    }

    private fun implementations(call: MethodRef): List<MethodRef> =
        graph.projectClasses()
            .filter { !calls.isAbstract(it) && graph.sourceSetOf(it) != SourceSet.TEST && call.className in graph.allSupertypesOf(it) }
            .filter { call.methodName in graph.declaredMethodsOf(it) }
            .sortedBy { it.value }
            .map { MethodRef(it, call.methodName) }

    private fun projectMethod(callee: MethodRef): MethodRef? =
        (listOf(callee.className) + graph.allSupertypesOf(callee.className))
            .firstOrNull { callee.methodName in graph.declaredMethodsOf(it) }
            ?.let { MethodRef(it, callee.methodName) }

    private companion object {
        val DECISIONS = setOf(BranchKind.IF, BranchKind.ELSE, BranchKind.WHEN, BranchKind.WHEN_ENTRY)
        val CONDITIONAL = DECISIONS + BranchKind.ELVIS + BranchKind.SAFE_CALL + BranchKind.CATCH
        val HTTP_VERBS = setOf("get", "post", "put", "delete", "patch", "head", "options")
        const val MAX_STEPS = 50_000
        val GENERATED = Regex("""(get|set|is)[A-Z].*|component\d+|copy|hashCode|equals|toString""")

        fun written(callee: MethodRef) = MethodRef(callee.className, callee.methodName.removePrefix("access$").removeSuffix("\$default"))

        fun isPlumbing(method: MethodRef) = GENERATED.matches(method.methodName) || method.methodName.startsWith("<")

        fun armsFrom(items: List<BranchItem>, start: Int): List<Branch> {
            val first = items[start] as Branch
            if (first.kind != BranchKind.IF) return listOf(first)
            val more = items.drop(start + 1).takeWhile { it is Branch && (it.kind == BranchKind.ELSE || it.label.startsWith("else if")) }
            return listOf(first) + more.map { it as Branch }
        }

        fun exits(arm: Branch): Boolean = when (arm.kind) {
            BranchKind.WHEN -> arm.children.any { it is Branch && exits(it) }
            in CONDITIONAL -> when (val last = arm.children.lastOrNull()) {
                is Exit -> true
                is LambdaBody -> last.children.lastOrNull().let { it is Exit && it.kind == ExitKind.RETURN && !it.text.startsWith("return@") }
                else -> false
            }
            else -> false
        }
    }
}
