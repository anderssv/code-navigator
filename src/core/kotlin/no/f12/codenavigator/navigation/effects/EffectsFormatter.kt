package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

object EffectsFormatter {

    fun text(result: EffectsResult): String {
        val lines = mutableListOf<String>()
        fun where(m: MethodRef, line: Int?) = (result.sourceFiles[m] ?: "?") + (line?.let { ":$it" } ?: "")
        fun short(m: MethodRef) = "${m.className.value.substringAfterLast('.')}.${m.methodName}"
        fun render(nodes: List<EffectNode>, indent: String) {
            for (node in nodes) when (node) {
                is EffectNode.Level -> {
                    lines += "$indent${node.name} { }  ${where(node.inMethod, node.line)}"
                    render(node.children, "$indent  ")
                }
                is EffectNode.Effect -> {
                    val detail = node.detail?.let { "  $it" } ?: ""
                    lines += "$indent${node.kind}  ${short(node.call)}$detail  (${short(node.inMethod)})  ${where(node.inMethod, node.line)}"
                }
            }
        }
        render(result.nodes, "")
        return lines.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString("\n")
    }
}
