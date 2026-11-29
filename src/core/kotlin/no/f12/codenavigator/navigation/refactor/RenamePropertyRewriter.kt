package no.f12.codenavigator.navigation.refactor

import no.f12.codenavigator.formatting.escapeJson
import no.f12.codenavigator.formatting.parseJsonObject

import java.io.File

data class RenamePropertyResult(
    val changes: List<RenameChange>,
    val warnings: List<String> = emptyList(),
) {
    fun toJson(): String =
        """{"changes":${changesToJson(changes)},"warnings":${warnings.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }}}"""

    companion object {
        fun fromJson(json: String): RenamePropertyResult {
            val obj = parseJsonObject(json)
            return RenamePropertyResult(changesFromJson(obj), (obj["warnings"] as? List<*>).orEmpty().map { it as String })
        }
    }
}

object RenamePropertyRewriter {

    fun rename(
        sourceRoots: List<File>,
        className: String,
        propertyName: String,
        newName: String,
        preview: Boolean = false,
        classesRoots: List<File> = emptyList(),
        /** Library jars and dirs the sources compile against: uses through library types only resolve with them. */
        dependencyClasspath: List<java.nio.file.Path> = emptyList(),
    ): RenamePropertyResult {
        val callSiteFiles = if (classesRoots.isEmpty()) emptySet() else accessorNames(propertyName)
            .flatMapTo(mutableSetOf()) { RenameLocationFinder.findCallSiteFiles(classesRoots, className, it) }
        val classpath = if (classesRoots.isEmpty()) null else classesRoots.map { it.toPath() } + dependencyClasspath
        return edit(sourceRoots, className, propertyName, newName, preview, callSiteFiles, classpath)
    }

    /** The JVM accessors of a Kotlin property: what the bytecode calls. */
    fun accessorNames(property: String): List<String> {
        val cap = property.replaceFirstChar { it.uppercase() }
        val isBoolean = property.startsWith("is") && property.length > 2 && property[2].isUpperCase()
        return if (isBoolean) listOf(property, "set" + property.drop(2)) else listOf("get$cap", "set$cap")
    }

    /**
     * The source edits, given the files the bytecode says use the property. Both build tools end here. With a
     * [classpath], edits come from resolution (see [ResolvedRename]); without one, or if the property isn't found by
     * resolution, by name as before.
     */
    fun edit(
        sourceRoots: List<File>,
        className: String,
        propertyName: String,
        newName: String,
        preview: Boolean,
        callSiteFiles: Set<String>,
        classpath: List<java.nio.file.Path>?,
    ): RenamePropertyResult {
        val resolved = classpath?.let { cp ->
            KotlinReferenceResolver.tryBuild(sourceRoots, cp)?.use { ResolvedRename.memberEdits(it, className, propertyName, newName) }
        }
        if (resolved != null) {
            val (changes, warnings) = ResolvedRename.apply(sourceRoots, resolved, callSiteFiles, preview)
            return RenamePropertyResult(changes, warnings)
        }
        return PsiRenamePropertyRewriter.rename(sourceRoots, className, propertyName, newName, preview)
    }
}
