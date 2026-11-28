package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonStringArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.navigation.types.SourceSet

object ChangeImpactFormatter {

    private fun plural(n: Int, word: String, pluralWord: String = word + "s") = "$n " + if (n == 1) word else pluralWord

    private fun ChangeImpact.changedText(): String {
        val classes = changed.map { it.className }.distinct()
        return when {
            changed.size == 1 -> changed.single().qualifiedName
            classes.size == 1 -> classes.single().toString()
            else -> "${plural(changed.size, "changed method")} in ${plural(classes.size, "class", "classes")}"
        }
    }

    fun summaryLine(impact: ChangeImpact): String {
        val files = impact.impacted.mapNotNull { m -> m.sourceFile?.let { Triple(m.method.className.packageName(), it, m.sourceSet == SourceSet.TEST) } }.distinct()
        val test = files.count { it.third }
        val levels = impact.impacted.maxOfOrNull { it.distance } ?: 0
        return buildString {
            append("Change impact of ${impact.changedText()}: ${plural(impact.impacted.size, "impacted method")} in ${plural(files.size, "file")} ")
            append("(prod ${files.size - test}, test $test), ")
            if (impact.endpoints.isNotEmpty()) append("${plural(impact.endpoints.size, "endpoint")}, ")
            append("${plural(impact.entryPoints.size, "entry point")}, ")
            append("${plural(impact.testClasses.size, "test class", "test classes")}, ${plural(levels, "level")} deep")
            if (impact.cutAtDepth > 0) append("; ${plural(impact.cutAtDepth, "branch", "branches")} cut at the depth limit, raise depth to see further")
        }
    }

    private fun ImpactedMethod.line(): String {
        val where = sourceFile?.let { " $it" + (lineNumber?.let { n -> ":$n" } ?: "") } ?: ""
        val set = sourceSet?.let { " [${it.label}]" } ?: ""
        val fw = entryReason?.let { " — $it" } ?: ""
        val name = if (method.methodName == "<field>") "${method.className} (holds the type)" else method.qualifiedName
        return "$name$where$set$fw"
    }

    fun format(impact: ChangeImpact, format: OutputFormat, verbose: Boolean = false): String = when (format) {
        OutputFormat.JSON -> formatJson(impact, verbose)
        else -> formatText(impact, verbose)
    }

    /** The full list is long and the same on every run: only with verbose, otherwise a pointer to it. */
    private fun StringBuilder.appendRules(verbose: Boolean) {
        if (verbose) appendLine("Entry points are: " + EntryPointAnnotations.RULES.joinToString("; ") + ".")
        else appendLine("(Entry points: main, framework annotations and methods nothing calls; verbose lists the annotations.)")
    }

    private fun formatText(impact: ChangeImpact, verbose: Boolean): String = buildString {
        appendLine(summaryLine(impact))
        if (impact.impacted.isEmpty()) {
            appendLine("Nothing in the project calls or references it.")
            appendLine()
            appendRules(verbose)
            return@buildString
        }
        if (impact.changed.map { it.className }.distinct().size > 1) {
            appendLine()
            appendLine("Changed:")
            impact.changed.map { it.qualifiedName }.sorted().forEach { appendLine("  $it") }
        }
        if (impact.endpoints.isNotEmpty()) {
            appendLine()
            appendLine("Endpoints:")
            impact.endpoints.forEach { appendLine("  $it") }
        }
        if (impact.entryPoints.isNotEmpty()) {
            appendLine()
            appendLine("Entry points:")
            impact.entryPoints.forEach { appendLine("  ${it.line()}") }
        }
        if (impact.testClasses.isNotEmpty()) {
            appendLine()
            appendLine("Tests to run:")
            impact.testClasses.forEach { appendLine("  $it") }
        }
        appendLine()
        appendLine("Impacted, by package:")
        impact.impacted.groupBy { it.method.className.packageName().toString() }.toSortedMap().forEach { (pkg, methods) ->
            appendLine("  ${pkg.ifEmpty { "(default package)" }}")
            methods.sortedWith(compareBy({ it.distance }, { it.method.qualifiedName })).forEach { appendLine("    ${it.distance} ${it.line()}") }
        }
        appendLine()
        appendRules(verbose)
    }.trimEnd()

    private fun ImpactedMethod.toJson() = jsonObject(
        "method" to method.qualifiedName,
        "distance" to distance,
        "sourceFile" to sourceFile,
        "line" to lineNumber,
        "sourceSet" to sourceSet?.label,
        "entryReason" to entryReason,
    )

    private fun formatJson(impact: ChangeImpact, verbose: Boolean): String = jsonObject(
        "changed" to JsonRaw(jsonStringArray(impact.changed.map { it.qualifiedName }.sorted())),
        "summary" to summaryLine(impact),
        "impacted" to JsonRaw(jsonArray(impact.impacted) { it.toJson() }),
        "entryPoints" to JsonRaw(jsonArray(impact.entryPoints) { it.toJson() }),
        "endpoints" to JsonRaw(jsonArray(impact.endpoints) { e ->
            jsonObject("verb" to e.verb, "path" to e.path, "guards" to JsonRaw(jsonStringArray(e.guards)))
        }),
        "testClasses" to JsonRaw(jsonStringArray(impact.testClasses.map { it.toString() })),
        "cutAtDepth" to impact.cutAtDepth,
        "entryPointRules" to if (verbose) JsonRaw(jsonStringArray(EntryPointAnnotations.RULES)) else null,
    )
}
