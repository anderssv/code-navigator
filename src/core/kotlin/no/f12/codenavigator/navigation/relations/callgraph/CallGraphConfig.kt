package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.registry.ParamDef
import no.f12.codenavigator.registry.TaskRegistry
import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet

data class CallGraphConfig(
    val method: String,
    val maxDepth: Int,
    val projectOnly: Boolean,
    val filterSynthetic: Boolean,
    val scope: Scope,
    val format: OutputFormat,
    /** Only meaningful for CALLEES: max polymorphic implementors expanded per interface call site. */
    val maxImplementors: Int = CallTreeBuilder.DEFAULT_MAX_IMPLEMENTORS,
    /** Only meaningful for CALLEES: lay out each node's callees in the branches of its Kotlin source. */
    val branches: Boolean = false,
) {
    fun buildFilter(graph: CallGraph, direction: CallDirection = CallDirection.CALLERS): ((MethodRef) -> Boolean)? {
        val filters = buildList {
            if (projectOnly) add(graph.projectClassFilter())
            if (filterSynthetic) {
                // Callers of a lambda-DSL body (route/builder blocks) are real call sites, not noise —
                // only treat $lambda$-named methods as generated when resolving CALLEES.
                // Same for constructors/static initializers (anonymous-object and property-initializer bodies).
                val inCalleeRole = direction == CallDirection.CALLEES
                add { ref: MethodRef -> !ref.isGenerated(treatLambdaBodyAsGenerated = inCalleeRole, treatInitializersAsGenerated = inCalleeRole) }
                // Field reads on compiler-made classes are coroutine/lambda bookkeeping (label, result, captured values).
                add { ref: MethodRef -> !(ref.methodName.startsWith("<field:") && ref.className.isSynthetic()) }
                // `is`, `as`, `catch` and `X::class` name a class without calling it: they keep it alive, they are not callees.
                add { ref: MethodRef -> ref.methodName != "<class-literal>" }
            }
            if (scope != Scope.ALL) add { ref: MethodRef -> scope.matchesSourceSet(graph.sourceSetOf(ref.className) ?: SourceSet.MAIN) }
        }
        return if (filters.isEmpty()) null else { ref -> filters.all { it(ref) } }
    }

    companion object {
        private const val LEGACY_METHOD_KEY = "method"

        fun parse(properties: Map<String, String?>): CallGraphConfig {
            val pattern = properties[TaskRegistry.CALL_PATTERN.name]
                ?: properties[LEGACY_METHOD_KEY]
            return CallGraphConfig(
                method = pattern
                    ?: throw IllegalArgumentException("Missing required property '${TaskRegistry.CALL_PATTERN.name}'"),
                maxDepth = TaskRegistry.DEPTH.parseFrom(properties).takeIf { it > 0 } ?: TaskRegistry.MAXDEPTH.parseFrom(properties),
                projectOnly = TaskRegistry.PROJECTONLY.parseFrom(properties),
                filterSynthetic = TaskRegistry.FILTER_SYNTHETIC.parseFrom(properties),
                scope = Scope.parse(TaskRegistry.SCOPE.parseFrom(properties)),
                format = ParamDef.parseFormat(properties),
                maxImplementors = TaskRegistry.MAX_IMPLEMENTORS.parseFrom(properties),
                branches = TaskRegistry.BRANCHES.parseFrom(properties),
            )
        }
    }
}
