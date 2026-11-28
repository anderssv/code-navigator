package no.f12.codenavigator.navigation.refactor

import java.io.File
import java.nio.file.Path

object MoveFileRewriter {

    fun move(
        sourceRoots: List<File>,
        fromFile: String,
        toPackage: String,
        classpath: List<Path> = emptyList(),
        preview: Boolean = false,
        parsedSources: ParsedSources? = null,
        moveTests: Boolean = false,
    ): MoveClassResult {
        val ps = parsedSources ?: run {
            val sourceFiles = collectSourceFiles(sourceRoots)
            if (sourceFiles.isEmpty()) return MoveClassResult(emptyList(), error = SourceScanMessages.noSources(sourceRoots))
            parseKotlinSources(sourceRoots, classpath)
        }
        if (ps.sources.isEmpty()) return MoveClassResult(emptyList(), error = SourceScanMessages.noSources(sourceRoots))

        // Find the source file matching the given path
        val normalizedFrom = fromFile.replace("\\", "/")
        // Whole path segments only: "Service.kt" must not match "UserService.kt".
        val matches = ps.sources.filter { sourceFile ->
            val normalizedFilePath = resolveOriginalPath(sourceFile, ps.sourceRoots).replace("\\", "/")
            normalizedFilePath == normalizedFrom || normalizedFilePath.endsWith("/$normalizedFrom")
        }
        if (matches.size > 1) {
            val paths = matches.map { resolveOriginalPath(it, ps.sourceRoots) }.sorted()
            return MoveClassResult(emptyList(), error = "'$fromFile' matches ${matches.size} files; give more of the path:\n" + paths.joinToString("\n") { "  $it" })
        }
        val resolvedFile = matches.singleOrNull()
            ?: return MoveClassResult(emptyList(), error = SourceScanMessages.fileNotFound(fromFile, ps.sources.size, sourceRoots))

        val filePath = resolveOriginalPath(resolvedFile, ps.sourceRoots)
        val content = resolvedFile.printAll()

        // Detect current package
        val oldPackage = MoveClassRewriter.packageOf(content)
            ?: return MoveClassResult(emptyList(), error = "$filePath has no package declaration; a file in the default package can't be moved.")

        if (oldPackage == toPackage) return MoveClassResult(emptyList())

        // Detect all declared classes
        val declaredClasses = MoveClassRewriter.extractDeclaredClassNames(content)

        if (declaredClasses.isEmpty()) {
            // Pure top-level file — use Kt facade path
            val fileName = File(filePath).nameWithoutExtension
            val ktFacadeName = "${fileName}Kt"
            val oldFqcn = "$oldPackage.$ktFacadeName"
            val newFqcn = "$toPackage.$ktFacadeName"
            return MoveClassRewriter.move(sourceRoots, oldFqcn, newFqcn, classpath, preview = true, ps, allowMultiClass = true, movedFile = filePath, moveTests = moveTests).verifiedMovedFile(filePath).writtenUnless(preview)
        }

        // Use first declared class as the entry point — the multi-class logic handles the rest
        val primaryClass = declaredClasses.first()
        val oldFqcn = "$oldPackage.$primaryClass"
        val newFqcn = "$toPackage.$primaryClass"
        return MoveClassRewriter.move(sourceRoots, oldFqcn, newFqcn, classpath, preview = true, ps, allowMultiClass = true, movedFile = filePath, moveTests = moveTests).verifiedMovedFile(filePath).writtenUnless(preview)
    }

    /** Computed in memory and checked first; only then written, so a refused move writes nothing. */
    private fun MoveClassResult.writtenUnless(preview: Boolean): MoveClassResult =
        also { if (!preview && error == null) MoveClassRewriter.applyMoves(this) }

    /** The move must have moved the file that was asked for; anything else is a bug, so it fails instead of reporting success. */
    private fun MoveClassResult.verifiedMovedFile(requested: String): MoveClassResult {
        val moved = movedFilePath ?: return this
        if (error != null || moved == requested) return this
        return MoveClassResult(emptyList(), error = "Refusing to move: the move would have changed $moved instead of the requested file $requested. Nothing was written.")
    }
}
