package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.navigation.branches.ConditionKind
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName

/** Where a call goes, seen from the class that makes it. [INSIDE]: same ring, or a class that has no ring. */
enum class Direction { IN, OUT, PORT, INSIDE }

/** Why a call's own tree isn't printed below it. */
enum class CutReason(val text: String) {
    RECURSIVE("recursive"),
    SHOWN_ABOVE("shown above"),
    WORK_LIMIT("not followed: work limit"),
    DEPTH_LIMIT("not followed: depth limit"),
    NO_IMPLEMENTATION("unknown from here: no implementation found"),
    NO_SOURCE("unknown from here: no Kotlin source"),
}

/** Why a branch in the outermost ring is worth a look, strongest first. */
enum class Candidate(val text: String, val why: String) {
    LEAKED_DECISION("leaked decision?", "works something out, then calls IN"),
    HIDDEN_RULE("hidden rule?", "works something out, calls nothing inwards"),
    SANDWICH("sandwich?", "calls IN, branches on an answer, calls IN again"),
    UNTRACED("condition not traced", "calls IN on a value whose origin isn't visible here"),
}

sealed interface DecisionNode {
    /** [implementations]: the production classes behind a port. */
    data class Call(
        val direction: Direction,
        val callee: MethodRef,
        val ring: Int?,
        val line: Int?,
        val children: List<DecisionNode> = emptyList(),
        val implementations: List<ClassName> = emptyList(),
        val cut: CutReason? = null,
    ) : DecisionNode

    /** An `if`, `when`, `catch`, loop and so on, or one arm of it, with the condition as written. */
    data class Choice(
        val label: String,
        val line: Int,
        val children: List<DecisionNode>,
        val condition: ConditionKind? = null,
        val candidate: Candidate? = null,
        val sourceFile: String? = null,
    ) : DecisionNode

    /** What runs only because no branch above it returned or threw. */
    data class Otherwise(val children: List<DecisionNode>) : DecisionNode

    data class Exit(val text: String, val line: Int) : DecisionNode

    /** Calls the method makes that no call in its source matched. */
    data class BranchNotKnown(val calls: List<Call>) : DecisionNode
}

/** Every marked choice in these trees, strongest first, each once. */
fun List<DecisionNode>.candidates(): List<DecisionNode.Choice> {
    fun within(nodes: List<DecisionNode>): List<DecisionNode.Choice> = nodes.flatMap { node ->
        when (node) {
            is DecisionNode.Choice -> listOf(node).filter { it.candidate != null } + within(node.children)
            is DecisionNode.Call -> within(node.children)
            is DecisionNode.Otherwise -> within(node.children)
            is DecisionNode.BranchNotKnown -> within(node.calls)
            is DecisionNode.Exit -> emptyList()
        }
    }
    return within(this).distinctBy { Triple(it.sourceFile, it.line, it.label) }.sortedBy { it.candidate }
}

/** Each class's ring (0 is innermost) and the interfaces implemented in the outermost one. */
data class Rings(val ringOf: Map<ClassName, Int>, val ports: Set<ClassName>) {
    val outermost: Int? = ringOf.values.maxOrNull()

    fun isOutermost(cls: ClassName): Boolean = outermost != null && ringOf[cls] == outermost

    fun direction(from: ClassName, to: ClassName): Direction {
        if (to in ports) return Direction.PORT
        val here = ringOf[from] ?: return Direction.INSIDE
        val there = ringOf[to] ?: return Direction.INSIDE
        return when {
            there < here -> Direction.IN
            there > here -> Direction.OUT
            else -> Direction.INSIDE
        }
    }
}
