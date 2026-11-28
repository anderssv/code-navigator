package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.annotation.AnnotationExtractor
import no.f12.codenavigator.navigation.bytecode.SkippedFileReporter
import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesConfig
import no.f12.codenavigator.navigation.relations.callgraph.FindUsagesOrchestrator
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.relations.callgraph.SourcePositionResolver
import no.f12.codenavigator.navigation.relations.implementors.InterfaceRegistryCache
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.GroupBy
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

data class ChangeImpactOutput(
    val impact: ChangeImpact?,
    /** What was looked for, for the "not found" message. */
    val target: String,
    val skippedFileWarning: String?,
)

object ChangeImpactOrchestrator {

    private sealed interface Target {
        data class Method(val classPattern: String, val name: String) : Target
        data class Type(val classPattern: String) : Target
    }

    fun run(config: ChangeImpactConfig, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File): ChangeImpactOutput {
        val classDirectories = taggedDirs.map { it.first }
        val result = CallGraphCache.getOrBuildTagged(File(cacheDir, no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache.FILE_NAME), taggedDirs)
        val skipped = SkippedFileReporter.report(result.skippedFiles, File(cacheDir, "skipped-files.txt"))
        val graph = result.data

        val target = resolveTarget(config, classDirectories)
        val targetText = config.pattern ?: "${config.file}:${config.line}"
        val classes = matchClasses(graph, when (target) { is Target.Method -> target.classPattern; is Target.Type -> target.classPattern })
        val seeds = when (target) {
            is Target.Method -> classes.filter { target.name in graph.declaredMethodsOf(it) }.mapTo(mutableSetOf()) { MethodRef(it, target.name) }
            is Target.Type -> classes.flatMapTo(mutableSetOf()) { cls -> graph.declaredMethodsOf(cls).map { MethodRef(cls, it) } }
        }
        if (seeds.isEmpty()) return ChangeImpactOutput(null, targetText, skipped)

        val directUsers = if (target is Target.Type) typeUsers(classes, taggedDirs, cacheDir) else emptySet()
        val interfaces = InterfaceRegistryCache.getOrBuild(File(cacheDir, "interface-registry.cache"), classDirectories).data
        val annotations = AnnotationExtractor.scanAll(classDirectories)

        val impact = ChangeImpactAnalyzer.analyze(
            graph, seeds, config.depth,
            filter = filter(graph, config.scope),
            classToInterfaces = interfaces.classToInterfacesMap(),
            methodAnnotations = annotations.methodAnnotations,
            directUsers = directUsers,
            changedClasses = if (target is Target.Type) classes.toSet() else emptySet(),
        )
        return ChangeImpactOutput(impact, targetText, skipped)
    }

    private fun resolveTarget(config: ChangeImpactConfig, classDirectories: List<File>): Target {
        if (config.file != null) {
            return when (val at = SourcePositionResolver.resolve(classDirectories, config.file, config.line!!)) {
                is SourcePositionResolver.Target.Method -> Target.Method(at.owner, at.name)
                is SourcePositionResolver.Target.Type -> Target.Type(at.owner)
            }
        }
        val pattern = config.pattern!!
        val last = pattern.substringAfterLast('.')
        return when {
            last.first().isUpperCase() -> Target.Type(pattern)
            !pattern.contains('.') -> Target.Method("", pattern)
            else -> Target.Method(pattern.substringBeforeLast('.'), last)
        }
    }

    /** Exact or simple-name match among project classes (`Person` and `a.b.Person` both find `a.b.Person`). */
    /** An empty pattern (a bare function name) matches every class; the method name narrows it down. */
    private fun matchClasses(graph: CallGraph, pattern: String): List<ClassName> =
        graph.projectClasses().filter { pattern.isEmpty() || it.toString() == pattern || it.toString().endsWith(".$pattern") }.sortedBy { it.toString() }

    private fun typeUsers(classes: List<ClassName>, taggedDirs: List<Pair<File, SourceSet>>, cacheDir: File): Set<MethodRef> =
        classes.flatMapTo(mutableSetOf()) { cls ->
            val usages = FindUsagesOrchestrator.run(
                FindUsagesConfig(
                    ownerClass = null, method = null, field = null, type = cls.toString(), outsidePackage = null,
                    filterSynthetic = true, scope = Scope.ALL, groupBy = GroupBy.NONE, raw = true, includeImpls = false,
                    format = no.f12.codenavigator.config.OutputFormat.TEXT,
                ),
                taggedDirs, cacheDir,
            ).usages
            usages.filter { it.callerClass != cls }.map { MethodRef(it.callerClass, it.callerMethod) }
        }

    private fun filter(graph: CallGraph, scope: Scope): (MethodRef) -> Boolean {
        val project = graph.projectClassFilter()
        return { ref ->
            project(ref) &&
                !ref.isGenerated(treatLambdaBodyAsGenerated = false, treatInitializersAsGenerated = false) &&
                (scope == Scope.ALL || scope.matchesSourceSet(graph.sourceSetOf(ref.className) ?: SourceSet.MAIN))
        }
    }
}
