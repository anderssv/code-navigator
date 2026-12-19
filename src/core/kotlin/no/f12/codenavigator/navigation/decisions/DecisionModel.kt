package no.f12.codenavigator.navigation.decisions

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
    data class Choice(val label: String, val line: Int, val children: List<DecisionNode>) : DecisionNode

    /** What runs only because no branch above it returned or threw. */
    data class Otherwise(val children: List<DecisionNode>) : DecisionNode

    data class Exit(val text: String, val line: Int) : DecisionNode

    /** Calls the method makes that no call in its source matched. */
    data class BranchNotKnown(val calls: List<Call>) : DecisionNode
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
