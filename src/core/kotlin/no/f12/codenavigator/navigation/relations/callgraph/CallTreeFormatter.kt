package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.SourceSet

import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.navigation.branches.BranchFormatter
import no.f12.codenavigator.navigation.branches.PlacedBody
import no.f12.codenavigator.navigation.types.ClassName

enum class CallDirection(
    val arrow: String,
    val emptyMessage: String,
    val resolve: (CallGraph, ClassName, String) -> Set<MethodRef>,
) {
    CALLERS("←", "(no callers)", { graph, cls, method -> graph.callersOf(cls, method) }),
    CALLEES("→", "(no callees)", { graph, cls, method -> graph.calleesOf(cls, method) }),
}

object CallTreeFormatter {
    fun format(
        graph: CallGraph,
        methods: List<MethodRef>,
        maxDepth: Int,
        direction: CallDirection,
        filter: ((MethodRef) -> Boolean)? = null,
    ): String {
        val trees = CallTreeBuilder.build(graph, methods, maxDepth, direction, filter)
        return renderTrees(trees, direction)
    }

    fun renderTrees(
        trees: List<CallTreeNode>,
        direction: CallDirection,
    ): String = buildString {
        trees.forEachIndexed { index, tree ->
            if (index > 0) appendLine()
            appendLine("${tree.method.qualifiedName}${formatAnnotationTags(tree.annotations)}")
            if (tree.children.isEmpty()) {
                append("  ${direction.emptyMessage}")
                val hint = inlineFunctionWarning(tree, direction) ?: frameworkEntryPointHint(tree, direction)
                if (hint != null) append(" — $hint")
            } else {
                val branches = tree.branches
                if (branches != null) appendLine(branchedBody(tree, branches, direction, "  ", llm = false)) else renderChildren(tree.children, direction, depth = 1)
                inlineFunctionWarning(tree, direction)?.let { appendLine(); append("  $it") }
            }
        }
    }.trimEnd()

    private fun formatAnnotationTags(annotations: List<AnnotationTag>): String =
        if (annotations.isEmpty()) "" else " [${annotations.joinToString(", ") { tag ->
            val params = if (tag.parameters.isNotEmpty()) {
                val paramStr = tag.parameters.entries.joinToString(", ") { "${it.key}=\"${it.value}\"" }
                "($paramStr)"
            } else {
                ""
            }
            val suffix = if (tag.framework != null) " [${tag.framework}]" else ""
            "@${tag.name.simpleName()}$params$suffix"
        }}]"

    private fun StringBuilder.renderChildren(
        children: List<CallTreeNode>,
        direction: CallDirection,
        depth: Int,
    ) {
        val indent = "  ".repeat(depth)
        for (node in children) {
            val sourceFile = node.sourceFile ?: "<unknown>"
            val lineRef = node.lineNumber?.let { ":$it" } ?: ""
            val sourceSetTag = node.sourceSet?.let { " [${it.label}]" } ?: ""
            val collapsedTag = collapsedImplementorsTag(node)
            appendLine("$indent${direction.arrow} ${node.method.qualifiedName} ($sourceFile$lineRef)${formatAnnotationTags(node.annotations)}$sourceSetTag$collapsedTag")
            val branches = node.branches
            if (branches != null && node.children.isNotEmpty()) {
                appendLine(branchedBody(node, branches, direction, "$indent  ", llm = false))
            } else if (node.children.isNotEmpty()) {
                renderChildren(node.children, direction, depth + 1)
            }
        }
    }

    /**
     * The warning that replaces a bare "(no callers)" for a Kotlin `inline` function. Without it the
     * output states, in the tool's own voice, that a live function has no callers — and cnav's agent
     * guidance tells agents not to cross-check with grep, so the two compound into deleting working
     * code. Shown whether or not callers were found, since any caller list for an inline function is
     * incomplete, not merely possibly-empty.
     */
    internal fun inlineFunctionWarning(node: CallTreeNode, direction: CallDirection): String? {
        if (direction != CallDirection.CALLERS || !node.isInline || node.children.isNotEmpty()) return null
        return "inline function — its callers are found from the compiler's inlining markers, and none were found. Classes built without debug info have no markers, so this result may be INCOMPLETE; check the source."
    }

    internal fun frameworkEntryPointHint(node: CallTreeNode, direction: CallDirection): String? {
        if (direction != CallDirection.CALLERS) return null
        val frameworkAnnotation = node.annotations.firstOrNull { it.framework != null } ?: return null
        return "@${frameworkAnnotation.name.simpleName()} is a ${frameworkAnnotation.framework} entry point; invoked by the framework at runtime."
    }

    /** Collapsed implementors, and "shown above" for a method whose callers/callees are already listed. */
    internal fun collapsedImplementorsTag(node: CallTreeNode): String {
        val collapsed = if (node.collapsedImplementorCount > 0) {
            no.f12.codenavigator.registry.toolText(" (+${node.collapsedImplementorCount} more implementor${if (node.collapsedImplementorCount == 1) "" else "s"}, use {pf:max-implementors} to see all)")
        } else {
            ""
        }
        return collapsed + if (node.shownAbove) " (shown above)" else ""
    }

    /**
     * When a pattern matches multiple methods all in the same class, and the pattern
     * matches the class name (not any method name individually), suggest cnavFindUsages.
     */
    fun classMatchHint(pattern: String, methods: List<MethodRef>): String? {
        if (methods.size < 2) return null
        val distinctClasses = methods.map { it.className }.distinct()
        if (distinctClasses.size != 1) return null

        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
        val className = distinctClasses.first()
        val classSimpleName = className.simpleName()

        if (!regex.containsMatchIn(classSimpleName)) return null

        val anyMethodMatchesDirectly = methods.any { regex.containsMatchIn(it.methodName) }
        if (anyMethodMatchesDirectly) return null

        return no.f12.codenavigator.registry.toolText(
            "Hint: Pattern '$pattern' matched all methods in $className. " +
                "If you want type-level references instead, use: {t:find-usages} {p:type=$classSimpleName}",
        )
    }

    fun formatJson(trees: List<CallTreeNode>, direction: CallDirection? = null): String =
        jsonArray(trees) { node -> renderCallNodeJson(node, direction, isRoot = true) }

    private fun renderCallNodeJson(node: CallTreeNode, direction: CallDirection? = null, isRoot: Boolean = false): String {
        val children = jsonArray(node.children) { child -> renderCallNodeJson(child) }
        val hint = if (isRoot && direction != null && node.children.isEmpty()) {
            frameworkEntryPointHint(node, direction)
        } else {
            null
        }
        val inlineWarning = if (isRoot && direction != null) inlineFunctionWarning(node, direction) else null
        return jsonObject(
            "method" to node.method.qualifiedName,
            "sourceFile" to node.sourceFile,
            "lineNumber" to node.lineNumber,
            "sourceSet" to node.sourceSet?.label,
            "annotations" to if (node.annotations.isNotEmpty()) JsonRaw(renderAnnotationTagsJson(node.annotations)) else null,
            "children" to JsonRaw(children),
            "branches" to node.branches?.let { JsonRaw(BranchFormatter.renderJson(it)) },
            "frameworkEntryPointHint" to hint,
            "collapsedImplementorCount" to if (node.collapsedImplementorCount > 0) node.collapsedImplementorCount else null,
            "shownAbove" to if (node.shownAbove) true else null,
            "inline" to if (node.isInline) true else null,
            "incompleteReason" to inlineWarning,
        )
    }

    private fun renderAnnotationTagsJson(tags: List<AnnotationTag>): String =
        tags.joinToString(",", "[", "]") { tag ->
            val params = if (tag.parameters.isNotEmpty()) {
                JsonRaw(jsonObject(*tag.parameters.map { (k, v) -> k to v }.toTypedArray()))
            } else {
                null
            }
            jsonObject(
                "name" to tag.name.value,
                "framework" to tag.framework,
                "parameters" to params,
            )
        }

    /**
     * One line an agent can read before deciding whether to read the tree: how many, where, prod vs test,
     * and whether the depth limit hid anything.
     */
    fun summaryLine(trees: List<CallTreeNode>, direction: CallDirection): String {
        val noun = if (direction == CallDirection.CALLERS) "caller" else "callee"
        val nodes = mutableListOf<Pair<CallTreeNode, Int>>()
        fun walk(node: CallTreeNode, depth: Int) {
            node.children.forEach { nodes += it to depth; walk(it, depth + 1) }
        }
        trees.forEach { walk(it, 1) }
        val distinct = nodes.distinctBy { it.first.method }
        val direct = trees.flatMap { it.children }.distinctBy { it.method }.size
        val files = distinct.mapNotNull { (n, _) -> n.sourceFile?.let { it to n.sourceSet } }.distinct()
        val prod = files.count { it.second != SourceSet.TEST }
        val test = files.size - prod
        val levels = nodes.maxOfOrNull { it.second } ?: 0
        val cut = nodes.count { it.first.cutAtDepth } + trees.count { it.cutAtDepth }
        fun plural(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
        return buildString {
            append("${plural(distinct.size, noun)} ($direct direct) in ${plural(files.size, "file")} (prod $prod, test $test), ${plural(levels, "level")} deep")
            if (cut > 0) append("; ${plural(cut, "branch").replace("branchs", "branches")} cut at the depth limit, raise maxdepth to see further")
        }
    }

    fun formatLlmWithSummary(trees: List<CallTreeNode>, direction: CallDirection): String =
        summaryLine(trees, direction) + "\n" + formatLlm(trees, direction)

    fun formatLlm(trees: List<CallTreeNode>, direction: CallDirection): String = buildString {
        trees.forEachIndexed { index, tree ->
            if (index > 0) appendLine()
            val lineRef = tree.lineNumber?.let { ":$it" } ?: ""
            append("${tree.method.qualifiedName} ${tree.sourceFile ?: "<unknown>"}$lineRef${formatAnnotationTagsLlm(tree.annotations)}")
            if (tree.children.isNotEmpty()) {
                val branches = tree.branches
                if (branches != null) {
                    appendLine()
                    append(branchedBody(tree, branches, direction, "  ", llm = true))
                } else {
                    renderChildrenLlm(tree.children, direction, 1)
                }
                inlineFunctionWarning(tree, direction)?.let { appendLine(); append("  $it") }
            } else {
                appendLine()
                append("  ${direction.emptyMessage}")
                val hint = inlineFunctionWarning(tree, direction) ?: frameworkEntryPointHint(tree, direction)
                if (hint != null) append(" — $hint")
            }
        }
    }.trimEnd()

    private fun StringBuilder.renderChildrenLlm(children: List<CallTreeNode>, direction: CallDirection, depth: Int) {
        val indent = "  ".repeat(depth)
        for (node in children) {
            val lineRef = node.lineNumber?.let { ":$it" } ?: ""
            val sourceSetTag = node.sourceSet?.let { " [${it.label}]" } ?: ""
            val collapsedTag = collapsedImplementorsTag(node)
            appendLine()
            append("$indent${direction.arrow} ${node.method.qualifiedName} ${node.sourceFile ?: "<unknown>"}$lineRef${formatAnnotationTagsLlm(node.annotations)}$sourceSetTag$collapsedTag")
            val branches = node.branches
            if (branches != null && node.children.isNotEmpty()) {
                appendLine()
                append(branchedBody(node, branches, direction, "$indent  ", llm = true))
            } else if (node.children.isNotEmpty()) {
                renderChildrenLlm(node.children, direction, depth + 1)
            }
        }
    }

    private fun formatAnnotationTagsLlm(annotations: List<AnnotationTag>): String =
        if (annotations.isEmpty()) "" else " [${annotations.joinToString(", ") { tag ->
            val params = if (tag.parameters.isNotEmpty()) {
                val paramStr = tag.parameters.entries.joinToString(",") { "${it.key}=\"${it.value}\"" }
                "($paramStr)"
            } else {
                ""
            }
            val suffix = if (tag.framework != null) " [${tag.framework}]" else ""
            "@${tag.name.simpleName()}$params$suffix"
        }}]"

    /**
     * A node's children printed inside its branches. Each child is printed with its own subtree the first
     * time it appears; a child called from several branches is marked "(see above)" after that.
     */
    private fun branchedBody(node: CallTreeNode, branches: PlacedBody, direction: CallDirection, indent: String, llm: Boolean): String {
        val byMethod = node.children.associateBy { it.method }
        val shown = mutableSetOf<MethodRef>()
        val renderCall = { callee: MethodRef, callIndent: String ->
            val child = byMethod[callee]
            if (child == null) {
                "$callIndent${direction.arrow} ${callee.qualifiedName}"
            } else {
                val first = shown.add(callee)
                val line = callIndent + nodeLine(child, direction, llm) + if (first) "" else " (see above)"
                if (!first || child.children.isEmpty()) line else line + "\n" + nodeBody(child, direction, "$callIndent  ", llm)
            }
        }
        return if (llm) BranchFormatter.renderLlm(branches, indent, renderCall) else BranchFormatter.renderText(branches, indent, renderCall)
    }

    private fun nodeBody(node: CallTreeNode, direction: CallDirection, indent: String, llm: Boolean): String {
        node.branches?.let { return branchedBody(node, it, direction, indent, llm) }
        val depth = indent.length / 2
        return if (llm) {
            buildString { renderChildrenLlm(node.children, direction, depth) }.removePrefix("\n")
        } else {
            buildString { renderChildren(node.children, direction, depth) }.trimEnd('\n')
        }
    }

    private fun nodeLine(node: CallTreeNode, direction: CallDirection, llm: Boolean): String {
        val lineRef = node.lineNumber?.let { ":$it" } ?: ""
        val sourceSetTag = node.sourceSet?.let { " [${it.label}]" } ?: ""
        val collapsedTag = collapsedImplementorsTag(node)
        val file = node.sourceFile ?: "<unknown>"
        return if (llm) {
            "${direction.arrow} ${node.method.qualifiedName} $file$lineRef${formatAnnotationTagsLlm(node.annotations)}$sourceSetTag$collapsedTag"
        } else {
            "${direction.arrow} ${node.method.qualifiedName} ($file$lineRef)${formatAnnotationTags(node.annotations)}$sourceSetTag$collapsedTag"
        }
    }
}
