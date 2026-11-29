package no.f12.codenavigator.analysis

import java.io.File

object FileToPackageMapper {

    private val SOURCE_ROOTS = listOf(
        "src/main/kotlin/",
        "src/main/java/",
        "src/test/kotlin/",
        "src/test/java/",
    )

    /** `src/<source set>/kotlin|java/` anywhere in a path: any module, any source set. */
    private val SOURCE_ROOT_ANYWHERE = Regex("""(?:^|/)src/[^/]+/(?:kotlin|java)/(.*)$""")
    private val PACKAGE_LINE = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE)
    private val SOURCE_EXTENSIONS = setOf("kt", "java")

    /**
     * The package of the source file at [filePath] (relative to [projectDir]). Read from the file's `package` line
     * when it exists, so any source layout works; otherwise (a file deleted since) from the path below its source
     * root. Null for files that aren't Kotlin or Java sources.
     */
    fun map(filePath: String, projectDir: File? = null): String? {
        val file = projectDir?.let { File(it, filePath) }
        if (file != null && file.isFile && file.extension in SOURCE_EXTENSIONS) {
            file.useLines { lines -> lines.take(200).joinToString("\n") }.let { head ->
                return PACKAGE_LINE.find(head)?.groupValues?.get(1) ?: ""
            }
        }
        val relativePath = SOURCE_ROOTS.firstOrNull { filePath.startsWith(it) }?.let { filePath.removePrefix(it) }
            ?: SOURCE_ROOT_ANYWHERE.find(filePath)?.groupValues?.get(1)
            ?: return null
        val lastSlash = relativePath.lastIndexOf('/')
        if (lastSlash < 0) return ""
        return relativePath.substring(0, lastSlash).replace('/', '.')
    }
}
