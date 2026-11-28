package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry

data class ChangeImpactConfig(
    val pattern: String?,
    val file: String?,
    val line: Int?,
    val depth: Int,
    val scope: Scope,
    val format: OutputFormat,
    val verbose: Boolean = false,
    val changedSince: String? = null,
) {
    companion object {
        fun parse(properties: Map<String, String?>): ChangeImpactConfig {
            val pattern = TaskRegistry.IMPACT_PATTERN.parseFrom(properties)
            val file = TaskRegistry.POSITION_FILE.parseFrom(properties)
            val line = TaskRegistry.POSITION_LINE.parseFrom(properties)?.toIntOrNull()
            val changedSince = TaskRegistry.IMPACT_CHANGED_SINCE.parseFrom(properties)
            require(pattern != null || file != null || changedSince != null) {
                "Give what changes: '${TaskRegistry.IMPACT_PATTERN.name}' (Class or Class.method, several separated by commas), '${TaskRegistry.POSITION_FILE.name}' + '${TaskRegistry.POSITION_LINE.name}', or '${TaskRegistry.IMPACT_CHANGED_SINCE.name}' (a git ref)"
            }
            require(file == null || line != null) { "'${TaskRegistry.POSITION_FILE.name}' needs '${TaskRegistry.POSITION_LINE.name}' (a line number) too" }
            val depth = TaskRegistry.IMPACT_DEPTH.parseFrom(properties)
            require(depth > 0) { "'${TaskRegistry.IMPACT_DEPTH.name}' must be 1 or more, got $depth" }
            return ChangeImpactConfig(pattern, file, line, depth, Scope.parse(TaskRegistry.SCOPE.parseFrom(properties)), ParamDef.parseFormat(properties), TaskRegistry.IMPACT_VERBOSE.parseFrom(properties), changedSince)
        }
    }
}
