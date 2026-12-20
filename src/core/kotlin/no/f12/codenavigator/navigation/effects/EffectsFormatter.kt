package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

object EffectsFormatter {

    /** Everything a run prints: per method a header and its numbered effects, or "none found" with what was looked for. */
    fun output(output: EffectsOutput, format: no.f12.codenavigator.config.OutputFormat): String = when (format) {
        no.f12.codenavigator.config.OutputFormat.JSON -> json(output)
        else -> output.results.joinToString("\n\n") { result ->
            val header = "Effects of ${result.root.qualifiedName}"
            if (result.nodes.isEmpty()) "$header\nNo effects found (looked for: ${output.kinds.joinToString(", ")})." +
                (cutNotes(result) + listOfNotNull(librariesNote(result), portsNote(result))).joinToString("") { "\n$it" }
            else "$header\n${text(result)}"
        }
    }

    fun json(output: EffectsOutput): String {
        fun node(n: EffectNode): String = when (n) {
            is EffectNode.Effect -> jsonObject("type" to "effect", "kind" to n.kind, "call" to n.call.qualifiedName, "in" to n.inMethod.qualifiedName, "line" to n.line, "detail" to n.detail)
            is EffectNode.Level -> jsonObject("type" to "level", "function" to n.name, "in" to n.inMethod.qualifiedName, "line" to n.line, "children" to JsonRaw(jsonArray(n.children, ::node)))
            is EffectNode.Condition -> jsonObject("type" to "condition", "label" to n.label, "line" to n.line, "children" to JsonRaw(jsonArray(n.children, ::node)))
            is EffectNode.ShownAbove -> jsonObject("type" to "shownAbove", "method" to n.method.qualifiedName)
            is EffectNode.Implementation -> jsonObject("type" to "implementation", "call" to n.call.qualifiedName, "implementation" to n.implementation.qualifiedName, "note" to n.note, "children" to JsonRaw(jsonArray(n.children, ::node)))
        }
        return jsonObject(
            "methods" to JsonRaw(jsonArray(output.results) { r ->
                jsonObject(
                    "method" to r.root.qualifiedName, "effects" to JsonRaw(jsonArray(r.nodes, ::node)),
                    "withoutSource" to JsonRaw(no.f12.codenavigator.formatting.jsonStringArray(r.withoutSource.map { it.qualifiedName })),
                    "unrecognisedPorts" to JsonRaw(jsonArray(r.unrecognisedPorts) { p ->
                        jsonObject("port" to p.port.qualifiedName, "implementation" to p.implementation.qualifiedName, "calls" to JsonRaw(no.f12.codenavigator.formatting.jsonStringArray(p.calls.map { it.qualifiedName })))
                    }),
                    "librariesWithoutRule" to JsonRaw(jsonArray(r.librariesWithoutRule) { l ->
                        jsonObject("library" to l.library, "in" to l.inMethod.qualifiedName, "calls" to JsonRaw(no.f12.codenavigator.formatting.jsonStringArray(l.calls.map { it.qualifiedName })))
                    }),
                )
            }),
            "lookedFor" to JsonRaw(no.f12.codenavigator.formatting.jsonStringArray(output.kinds)),
        )
    }

    fun text(result: EffectsResult): String {
        val lines = mutableListOf<String>()
        fun where(m: MethodRef, line: Int?) = (result.sourceFiles[m] ?: "?") + (line?.let { ":$it" } ?: "")
        val stepOf = java.util.IdentityHashMap<EffectNode, Int>()
        fun render(nodes: List<EffectNode>, indent: String) {
            for (node in nodes) { stepOf.putIfAbsent(node, lines.size + 1); when (node) {
                is EffectNode.Level -> {
                    lines += "$indent${node.name} { }  ${where(node.inMethod, node.line)}"
                    render(node.children, "$indent  ")
                }
                is EffectNode.Implementation -> {
                    lines += "$indent${short(node.call)} → ${short(node.implementation)}  (${node.note})"
                    render(node.children, "$indent  ")
                }
                is EffectNode.ShownAbove -> lines += "$indent${short(node.method)}  (effects shown above${node.nodes.firstNotNullOfOrNull { stepOf[it] }?.let { ", step $it" } ?: ""})"
                is EffectNode.Condition -> {
                    lines += "$indent${node.label}  :${node.line}"
                    render(node.children, "$indent  ")
                }
                is EffectNode.Effect -> {
                    val detail = node.detail?.let { "  $it" } ?: ""
                    lines += "$indent${node.kind}  ${short(node.call)}$detail  (${short(node.inMethod)})  ${where(node.inMethod, node.line)}"
                }
            } }
        }
        render(result.nodes, "")
        val numbered = lines.mapIndexed { i, l -> "${i + 1}. $l" }
        val note = if (result.withoutSource.isEmpty()) emptyList() else listOf(
            "No source for ${result.withoutSource.joinToString(", ") { short(it) }}: their effects are in bytecode order, branches not known.",
        )
        return (numbered + note + cutNotes(result) + listOfNotNull(librariesNote(result), portsNote(result))).joinToString("\n")
    }

    private fun cutNotes(result: EffectsResult): List<String> = listOfNotNull(
        "Cut short: the walk hit its work limit, so effects after this point are missing. Narrow the pattern.".takeIf { result.truncated },
        "Cut short: calls below the depth limit were not followed, so effects there are missing. Raise maxdepth.".takeIf { result.cutAtDepth },
    )

    private fun short(m: MethodRef) = "${m.className.value.substringAfterLast('.')}.${m.methodName}"

    private fun firstCalls(calls: List<MethodRef>) = calls.take(3).joinToString(", ") { short(it) } + if (calls.size > 3) ", …" else ""

    /** Libraries known to do I/O that no rule covers: without this, their calls would look like no effect. */
    fun librariesNote(result: EffectsResult): String? {
        if (result.librariesWithoutRule.isEmpty()) return null
        return "No effect rule for these libraries, which do I/O (declare the calls that change something in cnav-config.json \"effects\"): " +
            result.librariesWithoutRule.groupBy { it.library }.entries.joinToString("; ") { (library, uses) ->
                "$library (" + uses.joinToString(", ") { "${short(it.inMethod)} calls ${firstCalls(it.calls)}" } + ")"
            }
    }

    /** Ports into libraries cnav doesn't know: likely domain effects (signing, SMS) to declare. */
    fun portsNote(result: EffectsResult): String? {
        if (result.unrecognisedPorts.isEmpty()) return null
        return "Calls into libraries with no recognised effect (declare them in cnav-config.json \"effects\" if they change something outside): " +
            result.unrecognisedPorts.joinToString("; ") { p ->
                val calls = firstCalls(p.calls)
                val who = if (p.port == p.implementation) short(p.implementation) else "${short(p.port)} → ${short(p.implementation)}"
                "$who (calls $calls)"
            }
    }
}
