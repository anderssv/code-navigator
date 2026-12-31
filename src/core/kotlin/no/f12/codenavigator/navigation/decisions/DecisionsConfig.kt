package no.f12.codenavigator.navigation.decisions

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.impact.ChangeImpactConfig
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry

data class DecisionsConfig(
    val pattern: String?,
    val positions: List<Pair<String, Int>>,
    val maxDepth: Int,
    val onlyCandidates: Boolean,
    val scope: Scope,
    val format: OutputFormat,
) {
    companion object {
        fun parse(properties: Map<String, String?>): DecisionsConfig {
            val task = TaskRegistry.DECISIONS
            val pattern = task.parse(TaskRegistry.DECISIONS_PATTERN, properties)
            val file = task.parse(TaskRegistry.POSITION_FILE, properties)
            val line = task.parse(TaskRegistry.POSITION_LINE, properties)?.toIntOrNull()
            require(pattern != null || file != null) {
                "Give the entry point: '${TaskRegistry.DECISIONS_PATTERN.name}' (Class.method), or '${TaskRegistry.POSITION_FILE.name}' + '${TaskRegistry.POSITION_LINE.name}'"
            }
            val maxDepth = task.parse(TaskRegistry.DECISIONS_MAXDEPTH, properties)
            require(maxDepth > 0) { "'${TaskRegistry.DECISIONS_MAXDEPTH.name}' must be 1 or more, got $maxDepth" }
            val only = task.parse(TaskRegistry.DECISIONS_ONLY, properties)
            require(only == null || only == "candidates") { "'${TaskRegistry.DECISIONS_ONLY.name}' must be candidates, got $only" }
            return DecisionsConfig(
                pattern = pattern,
                positions = file?.let { ChangeImpactConfig.positionsOf(it, line) }.orEmpty(),
                maxDepth = maxDepth,
                onlyCandidates = only != null,
                scope = task.scope(properties),
                format = ParamDef.parseFormat(properties),
            )
        }
    }
}
