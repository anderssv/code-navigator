package no.f12.codenavigator.navigation.changedsince

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.bytecode.SourceSetResolver
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef

data class ChangedClassImpact(
    val className: ClassName,
    val sourceFile: String,
    val callers: Set<MethodRef>,
)

/** The changed classes in [scope], each with its callers in [scope], those with the most callers first. */
fun List<ChangedClassImpact>.inScope(scope: Scope, sourceSets: SourceSetResolver): List<ChangedClassImpact> =
    filter { sourceSets.isIn(scope, it.className) }
        .map { it.copy(callers = it.callers.filterTo(mutableSetOf()) { caller -> sourceSets.isIn(scope, caller.className) }) }
        .sortedByDescending { it.callers.size }

object ChangedSinceBuilder {

    fun build(
        changedClasses: Set<ClassName>,
        graph: CallGraph,
        projectOnly: Boolean,
    ): List<ChangedClassImpact> {
        val projectClassFilter = if (projectOnly) graph.projectClassFilter() else { _ -> true }

        return changedClasses.map { className ->
            val callers = graph.callersOfClass(className)
                .filter { it.className != className }
                .filter(projectClassFilter)
                .toSet()

            ChangedClassImpact(
                className = className,
                sourceFile = graph.sourceFileOf(className),
                callers = callers,
            )
        }.sortedByDescending { it.callers.size }
    }
}
