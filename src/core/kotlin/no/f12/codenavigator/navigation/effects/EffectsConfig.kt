package no.f12.codenavigator.navigation.effects

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.impact.ChangeImpactConfig
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry

data class EffectsConfig(
    val pattern: String?,
    val positions: List<Pair<String, Int>>,
    val changedSince: String?,
    val maxDepth: Int,
    val includeReads: Boolean,
    val scope: Scope,
    val format: OutputFormat,
) {
    companion object {
        fun parse(properties: Map<String, String?>): EffectsConfig {
            val task = TaskRegistry.EFFECTS
            val pattern = task.parse(TaskRegistry.EFFECTS_PATTERN, properties)
            val file = task.parse(TaskRegistry.POSITION_FILE, properties)
            val line = task.parse(TaskRegistry.POSITION_LINE, properties)?.toIntOrNull()
            val changedSince = task.parse(TaskRegistry.EFFECTS_CHANGED_SINCE, properties)
            require(pattern != null || file != null || changedSince != null) {
                "Give the method: '${TaskRegistry.EFFECTS_PATTERN.name}' (Class.method), '${TaskRegistry.POSITION_FILE.name}' + '${TaskRegistry.POSITION_LINE.name}', or '${TaskRegistry.EFFECTS_CHANGED_SINCE.name}' (a git ref)"
            }
            val maxDepth = task.parse(TaskRegistry.EFFECTS_MAXDEPTH, properties)
            require(maxDepth > 0) { "'${TaskRegistry.EFFECTS_MAXDEPTH.name}' must be 1 or more, got $maxDepth" }
            return EffectsConfig(
                pattern = pattern,
                positions = file?.let { ChangeImpactConfig.positionsOf(it, line) }.orEmpty(),
                changedSince = changedSince,
                maxDepth = maxDepth,
                includeReads = task.parse(TaskRegistry.INCLUDE_READS, properties),
                scope = Scope.parse(task.parse(TaskRegistry.SCOPE, properties)),
                format = ParamDef.parseFormat(properties),
            )
        }
    }
}
