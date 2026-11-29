package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.parseJsonObject

import no.f12.codenavigator.formatting.escapeJson

import java.io.File

data class RenameChange(
    val filePath: String,
    val before: String,
    val after: String,
)

data class CascadeCandidate(
    val className: String,
    val methodName: String,
    val paramName: String,
)

data class RenameResult(
    val changes: List<RenameChange>,
    val cascadeCandidates: List<CascadeCandidate> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    fun toJson(): String {
        val cascadeJson = if (cascadeCandidates.isNotEmpty()) {
            val candidates = cascadeCandidates.joinToString(",", "[", "]") { c ->
                """{"className":"${escapeJson(c.className)}","methodName":"${escapeJson(c.methodName)}","paramName":"${escapeJson(c.paramName)}"}"""
            }
            ""","cascadeCandidates":$candidates"""
        } else {
            ""
        }
        val warningsJson = if (warnings.isNotEmpty()) {
            val items = warnings.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }
            ""","warnings":$items"""
        } else {
            ""
        }
        return """{"changes":${changesToJson(changes)}$cascadeJson$warningsJson}"""
    }

    companion object {
        fun fromJson(json: String): RenameResult {
            val obj = parseJsonObject(json)
            val changes = changesFromJson(obj)
            val cascadeArr = obj["cascadeCandidates"] as? List<*> ?: emptyList<Any>()
            val cascadeCandidates = cascadeArr.map { item ->
                @Suppress("UNCHECKED_CAST")
                val map = item as Map<String, Any?>
                CascadeCandidate(
                    className = map["className"] as String,
                    methodName = map["methodName"] as String,
                    paramName = map["paramName"] as String,
                )
            }
            val warningsArr = obj["warnings"] as? List<*> ?: emptyList<Any>()
            val warnings = warningsArr.map { it as String }
            return RenameResult(changes, cascadeCandidates, warnings)
        }
    }
}

object RenameParamRewriter {

    private val CONSTRUCTOR_METHOD_NAMES = setOf("<init>", "<constructor>")

    fun rename(
        sourceRoots: List<File>,
        className: String,
        methodName: String,
        paramName: String,
        newName: String,
        preview: Boolean = false,
        classesRoots: List<File> = emptyList(),
        /** Library jars and dirs the sources compile against: calls through library types only resolve with them. */
        dependencyClasspath: List<java.nio.file.Path> = emptyList(),
    ): RenameResult {
        val bytecodeName = if (methodName in CONSTRUCTOR_METHOD_NAMES) "<init>" else methodName
        val callSiteFiles = if (classesRoots.isEmpty()) emptySet() else RenameLocationFinder.findCallSiteFiles(classesRoots, className, bytecodeName)
        val classpath = if (classesRoots.isEmpty()) null else classesRoots.map { it.toPath() } + dependencyClasspath
        return edit(sourceRoots, className, methodName, paramName, newName, preview, callSiteFiles, classpath)
    }

    /**
     * The source edits, given the files the bytecode says call the function. Both build tools end here. With a
     * [classpath], edits come from resolution ([ResolvedRename.parameterEdits]); otherwise, or for a constructor
     * `val`/`var`, by name as before.
     */
    fun edit(
        sourceRoots: List<File>,
        className: String,
        methodName: String,
        paramName: String,
        newName: String,
        preview: Boolean,
        callSiteFiles: Set<String>,
        classpath: List<java.nio.file.Path>?,
    ): RenameResult {
        val resolved = classpath?.let { cp ->
            KotlinReferenceResolver.tryBuild(sourceRoots, cp)?.use { ResolvedRename.parameterEdits(it, className, methodName, paramName, newName) }
        }
        if (resolved != null) {
            val (changes, warnings) = ResolvedRename.apply(sourceRoots, resolved, callSiteFiles, preview)
            return RenameResult(changes, warnings = warnings)
        }
        return PsiRenameParamRewriter.rename(
            sourceRoots = sourceRoots,
            className = className,
            methodName = methodName,
            paramName = paramName,
            newName = newName,
            preview = preview,
        )
    }
}
