package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.cache.FileCache
import no.f12.codenavigator.navigation.bytecode.ScanResult
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

object CallGraphCache : FileCache<CallGraph>() {

    /**
     * In every cache file name: freshness is only checked by timestamp, so a cache written by an older version (fewer
     * edges, another format) would be read as fresh. Bump on any change to what the graph holds or how it is written.
     * v3: supertypes, owners resolved to the declaring class, ';' between method names.
     */
    private const val VERSION = "v3"
    const val FILE_NAME = "call-graph-$VERSION.cache"
    const val TEST_FILE_NAME = "test-call-graph-$VERSION.cache"

    private const val EDGES_HEADER = "[EDGES]"
    private const val SOURCES_HEADER = "[SOURCES]"
    private const val LINES_HEADER = "[LINES]"
    private const val SOURCE_SETS_HEADER = "[SOURCE_SETS]"
    private const val DECLARED_METHODS_HEADER = "[DECLARED_METHODS]"
    private const val TEST_ANNOTATED_HEADER = "[TEST_ANNOTATED]"
    private const val SUPERTYPES_HEADER = "[SUPERTYPES]"

    /** JVM method names can't contain ';' (unlike ','), so a Kotlin backtick name with a comma survives the cache. */
    private const val NAME_SEPARATOR = ";"

    override fun write(cacheFile: File, data: CallGraph) {
        writeLines(cacheFile) { writer ->
            writer.write(EDGES_HEADER)
            writer.newLine()
            data.forEachEdge { caller, callee ->
                writer.write(
                    listOf(
                        caller.className.toString(),
                        caller.methodName,
                        callee.className.toString(),
                        callee.methodName,
                    ).joinToString(FIELD_SEPARATOR),
                )
                writer.newLine()
            }
            writer.write(SOURCES_HEADER)
            writer.newLine()
            data.forEachSourceFile { className, sourceFile ->
                writer.write(
                    listOf(className.toString(), sourceFile).joinToString(FIELD_SEPARATOR),
                )
                writer.newLine()
            }
            writer.write(LINES_HEADER)
            writer.newLine()
            data.forEachLineNumber { method, lineNumber ->
                writer.write(
                    listOf(method.className.toString(), method.methodName, lineNumber.toString()).joinToString(FIELD_SEPARATOR),
                )
                writer.newLine()
            }
            writer.write(SOURCE_SETS_HEADER)
            writer.newLine()
            data.forEachSourceSet { className, sourceSet ->
                writer.write(
                    listOf(className.toString(), sourceSet.name).joinToString(FIELD_SEPARATOR),
                )
                writer.newLine()
            }
            writer.write(DECLARED_METHODS_HEADER)
            writer.newLine()
            data.forEachDeclaredMethod { className, methods ->
                writer.write(
                    listOf(className.toString(), methods.joinToString(NAME_SEPARATOR)).joinToString(FIELD_SEPARATOR),
                )
                writer.newLine()
            }
            writer.write(TEST_ANNOTATED_HEADER)
            writer.newLine()
            data.testAnnotatedClasses().forEach { className ->
                writer.write(className.toString())
                writer.newLine()
            }
            writer.write(SUPERTYPES_HEADER)
            writer.newLine()
            data.forEachSupertype { className, types ->
                writer.write(listOf(className.toString(), types.joinToString(NAME_SEPARATOR)).joinToString(FIELD_SEPARATOR))
                writer.newLine()
            }
        }
    }

    override fun read(cacheFile: File): CallGraph {
        val callerToCallees = mutableMapOf<MethodRef, MutableSet<MethodRef>>()
        val sourceFiles = mutableMapOf<ClassName, String>()
        val lineNumbers = mutableMapOf<MethodRef, Int>()
        val sourceSets = mutableMapOf<ClassName, SourceSet>()
        val declaredMethods = mutableMapOf<ClassName, Set<String>>()
        val testAnnotatedClasses = mutableSetOf<ClassName>()
        val supertypes = mutableMapOf<ClassName, List<ClassName>>()

        var section = ""
        cacheFile.useLines { lines ->
            lines.filter { it.isNotBlank() }.forEach { line ->
                when {
                    line == EDGES_HEADER -> section = EDGES_HEADER
                    line == SOURCES_HEADER -> section = SOURCES_HEADER
                    line == LINES_HEADER -> section = LINES_HEADER
                    line == SOURCE_SETS_HEADER -> section = SOURCE_SETS_HEADER
                    line == DECLARED_METHODS_HEADER -> section = DECLARED_METHODS_HEADER
                    line == TEST_ANNOTATED_HEADER -> section = TEST_ANNOTATED_HEADER
                    line == SUPERTYPES_HEADER -> section = SUPERTYPES_HEADER
                    section == EDGES_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        val caller = MethodRef(ClassName(parts[0]), parts[1])
                        val callee = MethodRef(ClassName(parts[2]), parts[3])
                        callerToCallees.getOrPut(caller) { mutableSetOf() }.add(callee)
                    }
                    section == SOURCES_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        sourceFiles[ClassName(parts[0])] = parts[1]
                    }
                    section == LINES_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        val method = MethodRef(ClassName(parts[0]), parts[1])
                        lineNumbers[method] = parts[2].toInt()
                    }
                    section == SOURCE_SETS_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        sourceSets[ClassName(parts[0])] = SourceSet.valueOf(parts[1])
                    }
                    section == DECLARED_METHODS_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        val methods = parts[1].split(NAME_SEPARATOR).filter { it.isNotEmpty() }.toSet()
                        if (methods.isNotEmpty()) {
                            declaredMethods[ClassName(parts[0])] = methods
                        }
                    }
                    section == TEST_ANNOTATED_HEADER -> testAnnotatedClasses.add(ClassName(line))
                    section == SUPERTYPES_HEADER -> {
                        val parts = line.split(FIELD_SEPARATOR)
                        supertypes[ClassName(parts[0])] = parts.getOrElse(1) { "" }.split(NAME_SEPARATOR).filter { it.isNotEmpty() }.map(::ClassName)
                    }
                }
            }
        }

        return CallGraph(callerToCallees, sourceFiles, lineNumbers, sourceSets, declaredMethods, testAnnotatedClasses, supertypes)
    }

    override fun build(classDirectories: List<File>): ScanResult<CallGraph> =
        CallGraphBuilder.build(classDirectories)

    /**
     * Cache file to use for a scope-limited scan. [CacheFreshness] only compares timestamps, so a
     * narrowed scan sharing `call-graph.cache` with the full-project tasks would silently read back
     * the wider graph. Give each scope its own file instead of invalidating on every scope switch.
     */
    fun cacheFileFor(cacheDir: File, scope: Scope): File =
        File(cacheDir, if (scope == Scope.ALL) FILE_NAME else "call-graph-$VERSION-${scope.name.lowercase()}.cache")

    fun getOrBuildTagged(
        cacheFile: File,
        taggedDirectories: List<Pair<File, SourceSet>>,
    ): ScanResult<CallGraph> {
        val classDirectories = taggedDirectories.map { it.first }
        if (isFresh(cacheFile, classDirectories)) {
            try {
                val cached = read(cacheFile)
                if (hasMatchingSourceSets(cached, taggedDirectories)) {
                    return ScanResult(cached, emptyList())
                }
            } catch (_: Exception) {
                cacheFile.delete()
            }
        }

        val result = CallGraphBuilder.buildTagged(taggedDirectories)
        write(cacheFile, result.data)
        return result
    }

    private fun hasMatchingSourceSets(
        cached: CallGraph,
        taggedDirectories: List<Pair<File, SourceSet>>,
    ): Boolean {
        val requestedSourceSets = taggedDirectories
            .filter { it.first.exists() }
            .map { it.second }
            .toSet()
        val cachedSourceSets = mutableSetOf<SourceSet>()
        cached.forEachSourceSet { _, sourceSet -> cachedSourceSets.add(sourceSet) }
        return requestedSourceSets == cachedSourceSets
    }
}
