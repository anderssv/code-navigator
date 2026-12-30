package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.formatting.jsonStringArray
import no.f12.codenavigator.navigation.decisions.DecisionsFormatter

object EntryPointsFormatter {

    const val LEGEND = "Way in = the outermost ring before the core, way out = behind a port. Choices on the way in are the ones to look at: should the core make them?"
    const val NONE = "No entry points found."

    fun output(output: EntryPointsOutput, format: OutputFormat): String = if (format == OutputFormat.JSON) json(output) else text(output)

    private fun text(output: EntryPointsOutput): String {
        if (output.found == 0) return (listOf(NONE) + output.notes).joinToString("\n")
        val split = if (output.ringsFound) " (way in + core + way out)" else ""
        val header = "${output.found} entry point${if (output.found == 1) "" else "s"}, ${output.changing} change${if (output.changing == 1) "s" else ""} something. Choices before a change: total$split."
        val cut = "+ = at least: calls past the depth or work limit were not followed.".takeIf { output.metrics.any { it.cutShort } }
        val rows = output.metrics.flatMap { m -> listOf(row(m, output.ringsFound)) + if (output.details) details(m, output.ringsFound) else emptyList() }
        return (listOf(header) + rows + listOfNotNull(cut, if (output.ringsFound) LEGEND else DecisionsFormatter.NO_RINGS) + output.notes).joinToString("\n")
    }

    private fun row(m: EntryPointMetrics, ringsFound: Boolean): String {
        val split = if (ringsFound) " (${Place.entries.joinToString(" + ") { m.count(it).toString() }})" else ""
        val changes = if (m.changes.isEmpty()) "changes nothing seen" else "changes ${m.systems.joinToString(", ")}"
        val mark = if (m.changesOnGet) "  ← a GET that changes something" else ""
        return "  ${m.choices.size}${if (m.cutShort) "+" else ""}$split  ${m.entryPoint.name}  ${m.sourceFile}${m.entryPoint.line?.let { ":$it" }.orEmpty()}  $changes$mark"
    }

    private fun details(m: EntryPointMetrics, ringsFound: Boolean) = m.choices.map {
        val place = if (ringsFound) it.place.text.padEnd(9) else ""
        "    $place${m.choiceFiles[it.method]}:${it.line}  ${it.label}"
    }

    private fun json(output: EntryPointsOutput): String = jsonObject(
        "found" to output.found,
        "changing" to output.changing,
        "ringsFound" to output.ringsFound,
        "entryPoints" to JsonRaw(jsonArray(output.metrics) { m ->
            jsonObject(
                "name" to m.entryPoint.name,
                "method" to m.entryPoint.method.qualifiedName,
                "sourceFile" to m.sourceFile,
                "line" to m.entryPoint.line,
                "choices" to JsonRaw(choices(m, output.ringsFound)),
                "changes" to JsonRaw(jsonArray(m.changes.groupBy(Systems::nameOf).entries.toList()) { (system, calls) ->
                    jsonObject("system" to system, "calls" to JsonRaw(jsonStringArray(calls.map { "${it.inMethod.qualifiedName}${it.line?.let { l -> ":$l" }.orEmpty()}" }.distinct())))
                }),
                "changesOnGet" to m.changesOnGet,
                "cutShort" to m.cutShort,
            )
        }),
        "notes" to JsonRaw(jsonStringArray(output.notes)),
    )

    private fun choices(m: EntryPointMetrics, ringsFound: Boolean): String {
        fun split(place: Place) = if (ringsFound) m.count(place) else null
        return jsonObject(
            "total" to m.choices.size, "wayIn" to split(Place.IN), "core" to split(Place.CORE), "wayOut" to split(Place.OUT),
            "list" to JsonRaw(jsonArray(m.choices) {
                jsonObject("place" to if (ringsFound) it.place.name else null, "sourceFile" to m.choiceFiles[it.method], "line" to it.line, "label" to it.label, "method" to it.method.qualifiedName)
            }),
        )
    }
}
