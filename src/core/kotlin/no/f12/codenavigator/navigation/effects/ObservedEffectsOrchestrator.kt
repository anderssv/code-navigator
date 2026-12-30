package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.JsonRaw
import no.f12.codenavigator.formatting.jsonArray
import no.f12.codenavigator.formatting.jsonObject
import no.f12.codenavigator.formatting.jsonStringArray
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.impact.ChangeImpactOrchestrator
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry
import java.io.File

data class ObservedEffectsConfig(val spans: String, val coverage: String?, val scope: Scope, val format: OutputFormat) {
    companion object {
        fun parse(properties: Map<String, String?>): ObservedEffectsConfig {
            val task = TaskRegistry.EFFECTS_OBSERVED
            val spans = task.parse(TaskRegistry.SPANS, properties)
            require(spans != null) { "Give '${TaskRegistry.SPANS.name}': a file or directory with the spans of a test run (OpenTelemetry JSON)" }
            return ObservedEffectsConfig(spans, task.parse(TaskRegistry.COVERAGE, properties), task.scope(properties), ParamDef.parseFormat(properties))
        }
    }
}

/** One method with effects: what the code can do, whether tests ran it, what a run saw it do. */
data class ObservedRow(
    val method: String,
    val static: Map<String, Int>,
    /** Null without a coverage report or when the report doesn't mention the class. */
    val covered: Boolean?,
    val observed: Map<String, Int>,
)

data class ObservedEffectsOutput(
    val spanCount: Int,
    val rows: List<ObservedRow>,
    /** Methods a run saw making calls that the static walk doesn't list for them (kind by method). */
    val notInStatic: List<ObservedRow>,
    val unattributed: Map<String, Int>,
    val details: Map<String, Set<String>>,
    val hasCoverage: Boolean,
)

/** Static effects of every method, joined with what a run of the tests observed (spans) and which methods ran (JaCoCo). */
object ObservedEffectsOrchestrator {

    fun run(config: ObservedEffectsConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File, projectDir: File, projectConfig: ProjectConfig): ObservedEffectsOutput {
        val graph = CallGraphCache.getOrBuildTagged(File(cacheDir, CallGraphCache.FILE_NAME), taggedDirs).data
        fun resolve(path: String) = File(path).takeIf { it.isAbsolute } ?: File(projectDir, path)
        val spansPath = resolve(config.spans)
        require(spansPath.exists()) { "No spans at ${config.spans}" }
        val observation = ObservedEffects.observe(ObservedSpans.read(spansPath))
        val coverage = config.coverage?.let { resolve(it) }?.also { require(it.exists()) { "No coverage report at ${config.coverage}" } }?.let(JacocoCoverage::read)

        val methods = graph.projectClasses()
            .filter { config.scope.matchesSourceSet(graph.sourceSetOf(it) ?: SourceSet.MAIN) }
            .flatMap { cls -> graph.declaredMethodsOf(cls).map { MethodRef(cls, it) } }.toSet()
        val static = ChangeImpactOrchestrator.effectCounts(graph, taggedDirs.map { it.first }, methods, projectConfig)
        val staticByName = static.mapKeys { it.key.qualifiedName }

        fun coveredFor(name: String): Boolean? {
            coverage ?: return null
            val cls = name.substringBeforeLast('.')
            return if (coverage.knows(cls.substringBefore('$'))) coverage.covers(cls.substringBefore('$'), name.substringAfterLast('.')) else null
        }
        val rows = staticByName.entries.sortedBy { it.key }.map { (name, counts) -> ObservedRow(name, counts, coveredFor(name), observation.perMethod[ObservedEffects.demangle(name)].orEmpty()) }
        val notInStatic = observation.perMethod.entries.sortedBy { it.key }.mapNotNull { (name, seen) ->
            val known = staticByName[name].orEmpty().ifEmpty { staticByName.entries.firstOrNull { ObservedEffects.demangle(it.key) == name }?.value.orEmpty() }
            seen.filterKeys { it != "DB read" && it !in known }.takeIf { it.isNotEmpty() }?.let { ObservedRow(name, known, coveredFor(name), it) }
        }
        return ObservedEffectsOutput(observation.spanCount, rows, notInStatic, observation.unattributed, observation.details, coverage != null)
    }
}

object ObservedEffectsFormatter {

    private fun counts(m: Map<String, Int>) = if (m.isEmpty()) "none" else m.entries.joinToString(", ") { "${it.value} ${it.key}" }

    fun format(output: ObservedEffectsOutput, format: OutputFormat): String = if (format == OutputFormat.JSON) json(output) else text(output)

    fun text(output: ObservedEffectsOutput): String = buildString {
        appendLine("Observed effects from ${output.spanCount} spans${if (output.hasCoverage) ", with coverage" else ""}: what each method can do, whether tests ran it, what the run saw it do.")
        if (output.rows.isEmpty()) appendLine("No method with effects found.")
        for (r in output.rows) {
            val covered = if (output.hasCoverage) "  ran: ${when (r.covered) { true -> "yes"; false -> "no"; null -> "unknown" }}" else ""
            appendLine("  ${r.method}  can: ${counts(r.static)}$covered  saw: ${counts(r.observed)}")
        }
        if (output.hasCoverage) {
            val withEffects = output.rows
            appendLine(
                "${withEffects.size} methods with effects: ${withEffects.count { it.observed.isNotEmpty() }} seen in the run, " +
                    "${withEffects.count { it.observed.isEmpty() && it.covered == true }} run but not seen, ${withEffects.count { it.covered == false }} not run by any test.",
            )
        } else {
            appendLine("${output.rows.size} methods with effects: ${output.rows.count { it.observed.isNotEmpty() }} seen in the run. Without coverage, \"none\" is not run, or not instrumented.")
        }
        if (output.notInStatic.isNotEmpty()) {
            appendLine("Seen in the run, not in the static walk (declare them in cnav-config.json \"effects\", or the method is called through something cnav doesn't follow):")
            output.notInStatic.forEach { appendLine("  ${it.method}: ${counts(it.observed)}") }
        }
        if (output.unattributed.isNotEmpty()) appendLine("Seen with no instrumented project method above it (test code, or methods not instrumented): ${counts(output.unattributed)}.")
    }.trimEnd()

    fun json(output: ObservedEffectsOutput): String {
        fun obj(m: Map<String, Int>) = JsonRaw(jsonObject(*m.entries.map { it.key to it.value }.toTypedArray()))
        fun row(r: ObservedRow) = jsonObject("method" to r.method, "static" to obj(r.static), "covered" to r.covered, "observed" to obj(r.observed))
        return jsonObject(
            "spans" to output.spanCount,
            "methods" to JsonRaw(jsonArray(output.rows, ::row)),
            "notInStatic" to JsonRaw(jsonArray(output.notInStatic, ::row)),
            "unattributed" to obj(output.unattributed),
            "details" to JsonRaw(jsonObject(*output.details.entries.map { it.key to JsonRaw(jsonStringArray(it.value.sorted())) }.toTypedArray())),
        )
    }
}
