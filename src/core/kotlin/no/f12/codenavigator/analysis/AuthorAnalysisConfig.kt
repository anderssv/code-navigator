package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.config.OutputFormat
import java.time.LocalDate

data class AuthorAnalysisConfig(
    val after: LocalDate,
    val minRevs: Int,
    val top: Int,
    val followRenames: Boolean,
    val scope: Scope,
    val format: OutputFormat,
) {
    companion object {
        fun parse(properties: Map<String, String?>): AuthorAnalysisConfig = AuthorAnalysisConfig(
            after = TaskRegistry.AFTER.parseFrom(properties),
            minRevs = TaskRegistry.MIN_REVS.parseFrom(properties),
            top = TaskRegistry.TOP.parseFrom(properties),
            followRenames = !TaskRegistry.NO_FOLLOW.parseFrom(properties),
            scope = TaskRegistry.AUTHORS.scope(properties),
            format = ParamDef.parseFormat(properties),
        )
    }
}
