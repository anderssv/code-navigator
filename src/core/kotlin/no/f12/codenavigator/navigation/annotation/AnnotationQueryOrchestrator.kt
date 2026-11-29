package no.f12.codenavigator.navigation.annotation

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.OutputWrapper
import no.f12.codenavigator.navigation.bytecode.SourceSetResolver

/** The whole annotations task after option parsing, the same for both build tools: the output to print. */
object AnnotationQueryOrchestrator {

    fun output(resolver: SourceSetResolver, config: AnnotationQueryConfig): String {
        val matches = AnnotationQueryBuilder.query(resolver.classDirectories, config.pattern, config.targets)
            .filter { resolver.sourceSetOf(it.className)?.let { ss -> config.scope.matchesSourceSet(ss) } ?: true }
        if (matches.isEmpty()) {
            return OutputWrapper.emptyResult(config.format, "No annotations matching '${config.pattern}' found.", AnnotationQueryFormatter.noResultsHints(config.pattern, config.targets))
        }
        return OutputWrapper.formatAndWrap(config.format) { format ->
            when (format) {
                OutputFormat.TEXT, OutputFormat.DIFF -> AnnotationQueryFormatter.format(matches)
                OutputFormat.JSON -> AnnotationQueryFormatter.formatJson(matches)
                OutputFormat.LLM -> AnnotationQueryFormatter.formatLlm(matches)
            }
        }
    }
}
