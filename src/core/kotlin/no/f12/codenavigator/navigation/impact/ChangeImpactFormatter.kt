package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonStringArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.navigation.ktor.Endpoint
import no.f12.codenavigator.navigation.types.SourceSet

object ChangeImpactFormatter {

    private fun plural(n: Int, word: String, pluralWord: String = word + "s") = "$n " + if (n == 1) word else pluralWord

    private val ACCESSOR = Regex("^(get|set)([A-Z].*)$")
    private val DATA_CLASS_GENERATED = Regex("^(component\\d+|copy|copy\\\$default)$")

    /** A changed property shows up as its getter/setter (and a data class's componentN/copy): one line per class. */
    private data class ChangedList(val methods: List<String>, val properties: Map<String, Set<String>>)

    private fun propertyName(afterPrefix: String): String = no.f12.codenavigator.navigation.bytecode.KotlinMethodFilter.propertyName(afterPrefix)

    private fun ChangeImpact.changedList(): ChangedList {
        val methods = mutableListOf<String>()
        val properties = sortedMapOf<String, MutableSet<String>>()
        for (m in changed) {
            val name = m.methodName
            val property = ACCESSOR.matchEntire(name)?.groupValues?.get(2)?.let(::propertyName)
                ?: name.takeIf { it.startsWith("is") && it.length > 2 && it[2].isUpperCase() }
            when {
                property != null -> properties.getOrPut(m.className.toString()) { sortedSetOf() } += property
                DATA_CLASS_GENERATED.matches(name) -> properties.getOrPut(m.className.toString()) { sortedSetOf() }
                else -> methods += m.qualifiedName
            }
        }
        properties.keys.removeAll { cls -> properties.getValue(cls).isEmpty() && methods.any { it.startsWith("$cls.") } }
        return ChangedList(methods.sorted(), properties)
    }

    private fun ChangeImpact.changedText(): String {
        val classes = changed.map { it.className }.distinct()
        val list = changedList()
        val propertyCount = list.properties.values.sumOf { it.size }
        return when {
            changed.size == 1 -> changed.single().qualifiedName
            propertyCount == 0 && classes.size == 1 -> classes.single().toString()
            propertyCount == 0 -> "${plural(list.methods.size, "changed method")} in ${plural(classes.size, "class", "classes")}"
            else -> "${plural(list.methods.size, "method")} and ${plural(propertyCount, "property", "properties")} in ${plural(classes.size, "class", "classes")}"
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

    /** The sections `only` can select, for scripts that want one list. */
    val SECTIONS = listOf("endpoints", "tests", "entry-points", "impacted", "changed", "effects")

    /** `p.Orders.approve: 1 DB write, 1 DB commit`, changed methods sorted. */
    private fun effectLines(impact: ChangeImpact): List<String> =
        impact.effects.entries.sortedBy { it.key.qualifiedName }.map { (method, counts) ->
            "${method.qualifiedName}: " + counts.entries.joinToString(", ") { (kind, n) -> "$n $kind" }
        }

    fun format(
        impact: ChangeImpact,
        format: OutputFormat,
        verbose: Boolean = false,
        only: String? = null,
        notes: List<String> = emptyList(),
    ): String = when {
        only != null -> formatOnly(impact, format, only)
        format == OutputFormat.JSON -> formatJson(impact, verbose, notes)
        else -> formatText(impact, verbose, notes)
    }

    /** One section, one item per line (JSON: an array), nothing else: for scripts. */
    private fun formatOnly(impact: ChangeImpact, format: OutputFormat, only: String): String {
        require(only in SECTIONS) { "only must be one of ${SECTIONS.joinToString(", ")}, got '$only'" }
        if (format == OutputFormat.JSON) return when (only) {
            "endpoints" -> jsonArray(impact.endpoints) { it.toJson() }
            "tests" -> jsonStringArray(impact.testClasses.map { it.toString() })
            "entry-points" -> jsonArray(impact.entryPoints) { it.toJson() }
            "impacted" -> jsonArray(impact.impacted) { it.toJson() }
            "effects" -> effectsJson(impact)
            else -> jsonStringArray(impact.changed.map { it.qualifiedName }.sorted())
        }
        return when (only) {
            "endpoints" -> impact.endpoints.map { it.toString() }
            "tests" -> impact.testClasses.map { it.toString() }
            "entry-points" -> impact.entryPoints.map { it.method.qualifiedName }
            "impacted" -> impact.impacted.map { it.method.qualifiedName }
            "effects" -> effectLines(impact)
            else -> impact.changed.map { it.qualifiedName }.sorted()
        }.ifEmpty { listOf("none") }.joinToString("\n")
    }

    private fun effectsJson(impact: ChangeImpact) = jsonArray(impact.effects.entries.sortedBy { it.key.qualifiedName }.toList()) { (method, counts) ->
        jsonObject("method" to method.qualifiedName, "counts" to JsonRaw(jsonObject(*counts.entries.map { it.key to it.value }.toTypedArray())))
    }

    private fun Endpoint.toJson() = jsonObject("verb" to verb, "path" to path, "guards" to JsonRaw(jsonStringArray(guards)))

    /** The full list is long and the same on every run: only with verbose, otherwise a pointer to it. */
    private fun StringBuilder.appendRules(verbose: Boolean) {
        if (verbose) appendLine("Entry points are: " + EntryPointAnnotations.RULES.joinToString("; ") + ".")
        else appendLine("(Entry points: main, framework annotations and methods nothing calls; verbose lists the annotations.)")
    }

    private fun formatText(impact: ChangeImpact, verbose: Boolean, notes: List<String>): String = buildString {
        appendLine(summaryLine(impact))
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("Skipped:")
            notes.forEach { appendLine("  $it") }
        }
        if (impact.changed.map { it.className }.distinct().size > 1) {
            appendLine()
            appendLine("Changed:")
            val list = impact.changedList()
            list.properties.forEach { (cls, props) -> if (props.isNotEmpty()) appendLine("  $cls: properties ${props.joinToString(", ")}") }
            list.methods.forEach { appendLine("  $it") }
        }
        if (impact.impacted.isEmpty()) {
            appendLine()
            appendLine("Nothing in the project calls or references it.")
            appendLine()
            appendRules(verbose)
            return@buildString
        }
        if (impact.effects.isNotEmpty()) {
            appendLine()
            appendLine(no.f12.codenavigator.registry.toolText("Effects ({t:effects} {p:pattern=<Class.method>} for their order):"))
            effectLines(impact).forEach { appendLine("  $it") }
        }
        if (impact.endpoints.isNotEmpty()) {
            appendLine()
            appendLine("Endpoints:")
            appendLine(EndpointGrouping.render(impact.endpoints, indent = "  "))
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

    private fun formatJson(impact: ChangeImpact, verbose: Boolean, notes: List<String>): String = jsonObject(
        "changed" to JsonRaw(jsonStringArray(impact.changed.map { it.qualifiedName }.sorted())),
        "summary" to summaryLine(impact),
        "impacted" to JsonRaw(jsonArray(impact.impacted) { it.toJson() }),
        "entryPoints" to JsonRaw(jsonArray(impact.entryPoints) { it.toJson() }),
        "effects" to JsonRaw(effectsJson(impact)),
        "endpoints" to JsonRaw(jsonArray(impact.endpoints) { it.toJson() }),
        "skipped" to if (notes.isEmpty()) null else JsonRaw(jsonStringArray(notes)),
        "testClasses" to JsonRaw(jsonStringArray(impact.testClasses.map { it.toString() })),
        "cutAtDepth" to impact.cutAtDepth,
        "entryPointRules" to if (verbose) JsonRaw(jsonStringArray(EntryPointAnnotations.RULES)) else null,
    )
}
