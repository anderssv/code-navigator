package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry

data class EntryPointsConfig(val pattern: String?, val maxDepth: Int, val all: Boolean, val top: Int, val scope: Scope, val format: OutputFormat) {
    companion object {
        fun parse(properties: Map<String, String?>): EntryPointsConfig {
            val task = TaskRegistry.ENTRY_POINTS
            val maxDepth = task.parse(TaskRegistry.ENTRY_POINTS_MAXDEPTH, properties)
            require(maxDepth > 0) { "'${TaskRegistry.ENTRY_POINTS_MAXDEPTH.name}' must be 1 or more, got $maxDepth" }
            return EntryPointsConfig(
                pattern = task.parse(TaskRegistry.ENTRY_POINTS_PATTERN, properties),
                maxDepth = maxDepth,
                all = task.parse(TaskRegistry.ENTRY_POINTS_ALL, properties),
                top = task.parse(TaskRegistry.TOP, properties),
                scope = task.scope(properties),
                format = ParamDef.parseFormat(properties),
            )
        }
    }
}
