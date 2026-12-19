package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.formatting.jsonStringArray
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

object DecisionsFormatter {

    const val LEGEND = "IN = towards the core, OUT = away from it, PORT = out through an interface the outermost ring implements. \"otherwise\" = when no branch above it left the function."
    const val NO_RINGS = "No ring boundary found (see the rings task), so calls have no IN/OUT marks."

    fun output(output: DecisionsOutput, format: OutputFormat): String = when {
        output.onlyCandidates -> onlyCandidates(output, format)
        format == OutputFormat.JSON -> json(output)
        else -> text(output)
    }

    private fun onlyCandidates(output: DecisionsOutput, format: OutputFormat): String = when {
        format == OutputFormat.JSON -> candidatesJson(output)
        !output.ringsFound -> NO_RINGS
        else -> candidateLines(output).ifEmpty { listOf("No candidates.") }.joinToString("\n")
    }

    private fun text(output: DecisionsOutput): String {
        val shown = output.trees.filter { it.nodes.isNotEmpty() }.ifEmpty { output.trees.take(1) }
        val leftOut = output.trees.size - shown.size
        val footer = listOfNotNull(
            "$leftOut entry point${if (leftOut == 1) "" else "s"} without branches or ring crossings left out.".takeIf { leftOut > 0 },
            candidates(output),
            if (output.ringsFound) LEGEND.takeIf { shown.any { it.nodes.isNotEmpty() } } else NO_RINGS,
        ) + output.notes
        val trees = shown.joinToString("\n\n") { tree ->
            (listOf(header(tree)) + lines(tree.nodes, "  ").ifEmpty { listOf("  No branches or ring crossings.") }).joinToString("\n")
        }
        return if (footer.isEmpty()) trees else trees + "\n\n" + footer.joinToString("\n")
    }

    private fun candidates(output: DecisionsOutput): String? {
        val found = candidateLines(output).ifEmpty { return null }
        return (listOf("Candidates to look at (outermost ring only):") + found.map { "  $it" }).joinToString("\n")
    }

    private fun candidateLines(output: DecisionsOutput): List<String> {
        val (sandwiches, listed) = output.trees.flatMap { it.nodes }.candidates().partition { it.candidate == Candidate.SANDWICH }
        val count = "${sandwiches.size} sandwich${if (sandwiches.size == 1) "" else "es"} (${Candidate.SANDWICH.why}): a weak sign, marked in the trees and listed in JSON."
        return listed.map { "${it.candidate!!.text}  ${it.sourceFile}:${it.line}  ${it.label}  (${it.candidate.why})" } + listOfNotNull(count.takeIf { sandwiches.isNotEmpty() })
    }

    private fun candidatesJson(output: DecisionsOutput): String = jsonArray(output.trees.flatMap { it.nodes }.candidates()) {
        jsonObject("candidate" to it.candidate!!.name, "sourceFile" to it.sourceFile, "line" to it.line, "label" to it.label)
    }

    private fun header(tree: EntryPointTree): String {
        val ring = tree.ring?.let { "  [ring $it${if (tree.outermost) ", outermost" else ""}]" }.orEmpty()
        return (tree.endpoints.map { it.toString() } + tree.method.qualifiedName).joinToString("  ") + "$ring  ${tree.sourceFile}${tree.line?.let { ":$it" }.orEmpty()}"
    }

    private fun json(output: DecisionsOutput): String = jsonObject(
        "entryPoints" to JsonRaw(jsonArray(output.trees) { tree ->
            jsonObject(
                "method" to tree.method.qualifiedName,
                "endpoints" to JsonRaw(jsonStringArray(tree.endpoints.map { it.toString() })),
                "ring" to tree.ring,
                "outermost" to tree.outermost,
                "sourceFile" to tree.sourceFile,
                "line" to tree.line,
                "tree" to JsonRaw(jsonArray(tree.nodes, ::json)),
            )
        }),
        "candidates" to JsonRaw(candidatesJson(output)),
        "ringsFound" to output.ringsFound,
        "notes" to JsonRaw(jsonStringArray(output.notes)),
    )

    private fun json(node: DecisionNode): String = when (node) {
        is DecisionNode.Call -> jsonObject(
            "type" to "call", "direction" to node.direction.name, "call" to node.callee.qualifiedName, "ring" to node.ring, "line" to node.line,
            "implementations" to JsonRaw(jsonStringArray(node.implementations.map { it.value })), "cut" to node.cut?.name,
            "children" to JsonRaw(jsonArray(node.children, ::json)),
        )
        is DecisionNode.Choice -> jsonObject("type" to "choice", "label" to node.label, "line" to node.line, "condition" to node.condition?.name, "candidate" to node.candidate?.name, "children" to JsonRaw(jsonArray(node.children, ::json)))
        is DecisionNode.Otherwise -> jsonObject("type" to "otherwise", "children" to JsonRaw(jsonArray(node.children, ::json)))
        is DecisionNode.Exit -> jsonObject("type" to "exit", "text" to node.text, "line" to node.line)
        is DecisionNode.BranchNotKnown -> jsonObject("type" to "branchNotKnown", "children" to JsonRaw(jsonArray(node.calls, ::json)))
    }

    fun lines(nodes: List<DecisionNode>, indent: String = ""): List<String> = nodes.flatMap { node ->
        val deeper = "$indent  "
        when (node) {
            is DecisionNode.Call -> listOf(indent + call(node) + at(node.line)) + lines(node.children, deeper)
            is DecisionNode.Choice -> listOf(indent + node.label + at(node.line) + node.candidate?.let { "  ← ${it.text}" }.orEmpty()) + lines(node.children, deeper)
            is DecisionNode.Otherwise -> listOf("${indent}otherwise") + lines(node.children, deeper)
            is DecisionNode.Exit -> listOf(indent + node.text + at(node.line))
            is DecisionNode.BranchNotKnown -> listOf("$indent(branch not known)") + lines(node.calls, deeper)
        }
    }

    private fun call(node: DecisionNode.Call): String {
        val cut = node.cut?.let { "  (${it.text})" }.orEmpty()
        return when (node.direction) {
            Direction.INSIDE -> short(node.callee) + cut
            Direction.PORT -> "PORT  ${short(node.callee)} → ${node.implementations.joinToString(", ") { it.value.substringAfterLast('.') }.ifEmpty { "?" }}$cut"
            else -> "${node.direction.name.padEnd(4)}  ${short(node.callee)}  [ring ${node.ring}]$cut"
        }
    }

    private fun short(method: MethodRef) = "${method.className.value.substringAfterLast('.')}.${method.methodName.substringBefore('-')}"

    private fun at(line: Int?) = line?.let { "  :$it" }.orEmpty()
}
