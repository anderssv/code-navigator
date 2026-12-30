package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.navigation.branches.BranchKind
import no.f12.codenavigator.navigation.decisions.Rings
import no.f12.codenavigator.navigation.effects.EffectNode
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import java.util.IdentityHashMap

/** Where a choice is made: in the outermost ring before the core is reached, inside, or in the outermost ring again behind a port. */
enum class Place(val text: String) { IN("way in"), CORE("core"), OUT("way out") }

data class Choice(val method: MethodRef, val line: Int, val label: String, val place: Place)

/** [choices]: those that decide whether one of [changes] happens, in the order they are met. */
data class ChangePaths(val choices: List<Choice>, val changes: List<EffectNode.Effect>) {

    companion object {
        private val COUNTED = setOf(BranchKind.IF, BranchKind.ELSE, BranchKind.WHEN, BranchKind.ELVIS, BranchKind.SAFE_CALL, BranchKind.CONDITIONAL_LAMBDA)

        fun of(nodes: List<EffectNode>, rings: Rings): ChangePaths = Reader(rings).run { read(nodes, crossed = false); ChangePaths(choices.values.toList(), changes.toList()) }

        private class Reader(private val rings: Rings) {
            val choices = linkedMapOf<Triple<MethodRef, Int, String>, Choice>()
            val changes = linkedSetOf<EffectNode.Effect>()
            private val seen = mapOf(true to IdentityHashMap<List<EffectNode>, Unit>(), false to IdentityHashMap<List<EffectNode>, Unit>())

            /** [crossed]: the core was reached on the way here. */
            fun read(nodes: List<EffectNode>, crossed: Boolean) {
                if (nodes in seen.getValue(crossed)) return
                seen.getValue(crossed)[nodes] = Unit
                nodes.filter(::leadsToChange).forEach { node ->
                    when (node) {
                        is EffectNode.Effect -> changes += node
                        is EffectNode.Level -> read(node.children, crossed || isInside(node.inMethod))
                        is EffectNode.ShownAbove -> read(node.nodes, crossed || isInside(node.method))
                        is EffectNode.Implementation -> read(node.children, crossed || !rings.isOutermost(node.call.className))
                        is EffectNode.Condition -> read(node.children, (node.origin?.let { choose(it, crossed) } ?: false) || crossed)
                    }
                }
            }

            /** Counts the choice, once however many of its arms lead to a change. Returns whether it is made inside. */
            private fun choose(origin: EffectNode.Origin, crossed: Boolean): Boolean {
                val inside = isInside(origin.method)
                if (origin.kind in COUNTED) choices.getOrPut(Triple(origin.method, origin.choiceLine, origin.choiceLabel)) {
                    Choice(origin.method, origin.choiceLine, origin.choiceLabel, if (inside) Place.CORE else if (crossed) Place.OUT else Place.IN)
                }
                return inside
            }

            private val leading = IdentityHashMap<List<EffectNode>, Boolean>()

            private fun leadsToChange(node: EffectNode): Boolean = when (node) {
                is EffectNode.Effect -> Systems.isChange(node)
                is EffectNode.Level -> anyChange(node.children)
                is EffectNode.ShownAbove -> anyChange(node.nodes)
                is EffectNode.Implementation -> anyChange(node.children)
                is EffectNode.Condition -> anyChange(node.children)
            }

            private fun anyChange(nodes: List<EffectNode>): Boolean = leading[nodes] ?: nodes.any(::leadsToChange).also { leading[nodes] = it }

            private fun isInside(method: MethodRef) = rings.ringOf[method.className]?.let { it != rings.outermost } ?: false
        }
    }
}
