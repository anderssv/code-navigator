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
            else -> classes.joinToString(", ")
        }
    }

    fun summaryLine(impact: ChangeImpact): String {
        val files = impact.impacted.mapNotNull { m -> m.sourceFile?.let { Triple(m.method.className.packageName(), it, m.sourceSet == SourceSet.TEST) } }.distinct()
        val test = files.count { it.third }
        val levels = impact.impacted.maxOfOrNull { it.distance } ?: 0
        return buildString {
            append("Change impact of ${impact.changedText()}: ${plural(impact.impacted.size, "impacted method")} in ${plural(files.size, "file")} ")
            append("(prod ${files.size - test}, test $test), ${plural(impact.entryPoints.size, "entry point")}, ")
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

    fun format(impact: ChangeImpact, format: OutputFormat): String = when (format) {
        OutputFormat.JSON -> formatJson(impact)
        else -> formatText(impact)
    }

    private fun formatText(impact: ChangeImpact): String = buildString {
        appendLine(summaryLine(impact))
        if (impact.impacted.isEmpty()) {
            appendLine("Nothing in the project calls or references it.")
            appendLine()
            appendLine("Entry points are: " + EntryPointAnnotations.RULES.joinToString("; ") + ".")
            return@buildString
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
        appendLine("Entry points are: " + EntryPointAnnotations.RULES.joinToString("; ") + ".")
    }.trimEnd()

    private fun ImpactedMethod.toJson() = jsonObject(
        "method" to method.qualifiedName,
        "distance" to distance,
        "sourceFile" to sourceFile,
        "line" to lineNumber,
        "sourceSet" to sourceSet?.label,
        "entryReason" to entryReason,
    )

    private fun formatJson(impact: ChangeImpact): String = jsonObject(
        "changed" to JsonRaw(jsonStringArray(impact.changed.map { it.qualifiedName }.sorted())),
        "summary" to summaryLine(impact),
        "impacted" to JsonRaw(jsonArray(impact.impacted) { it.toJson() }),
        "entryPoints" to JsonRaw(jsonArray(impact.entryPoints) { it.toJson() }),
        "testClasses" to JsonRaw(jsonStringArray(impact.testClasses.map { it.toString() })),
        "cutAtDepth" to impact.cutAtDepth,
        "entryPointRules" to JsonRaw(jsonStringArray(EntryPointAnnotations.RULES)),
    )
}
