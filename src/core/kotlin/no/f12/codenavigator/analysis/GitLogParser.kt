package no.f12.codenavigator.analysis

import java.time.LocalDate

data class FileChange(
    val added: Int,
    val deleted: Int,
    val path: String,
    /** The path this file was renamed from in this commit, or null if it wasn't a rename. */
    val renamedFrom: String? = null,
)

data class GitCommit(
    val hash: String,
    val date: LocalDate,
    val author: String,
    val files: List<FileChange>,
    /** How many files the commit changed, also when [files] holds only those in scope. */
    val changesetSize: Int = files.map { it.path }.distinct().size,
)

object GitLogParser {

    private val COMMIT_HEADER = Regex("^--([^-]+)--([0-9]{4}-[0-9]{2}-[0-9]{2})--(.+)$")


    fun filterBuildOutput(commits: List<GitCommit>): List<GitCommit> =
        commits.mapNotNull { commit ->
            val filtered = commit.files.filter { file ->
                !no.f12.codenavigator.git.Git.isBuildOutput(file.path)
            }
            if (filtered.isEmpty()) null
            else GitCommit(commit.hash, commit.date, commit.author, filtered)
        }

    fun parse(input: String): List<GitCommit> {
        if (input.isBlank()) return emptyList()

        val commits = mutableListOf<GitCommit>()
        var currentHash: String? = null
        var currentDate: LocalDate? = null
        var currentAuthor: String? = null
        var currentFiles = mutableListOf<FileChange>()

        for (line in input.lines()) {
            val headerMatch = COMMIT_HEADER.matchEntire(line)
            if (headerMatch != null) {
                if (currentHash != null) {
                    commits.add(GitCommit(currentHash, currentDate!!, currentAuthor!!, currentFiles.toList()))
                }
                currentHash = headerMatch.groupValues[1]
                currentDate = LocalDate.parse(headerMatch.groupValues[2])
                currentAuthor = headerMatch.groupValues[3]
                currentFiles = mutableListOf()
            } else if (line.isNotBlank() && currentHash != null) {
                val parts = line.split("\t")
                if (parts.size == 3) {
                    val added = parts[0].toIntOrNull() ?: 0
                    val deleted = parts[1].toIntOrNull() ?: 0
                    val (newPath, oldPath) = resolveRenamePath(parts[2])
                    currentFiles.add(FileChange(added, deleted, newPath, renamedFrom = oldPath))
                }
            }
        }

        if (currentHash != null) {
            commits.add(GitCommit(currentHash, currentDate!!, currentAuthor!!, currentFiles.toList()))
        }

        return commits
    }

    private val BRACE_RENAME = Regex("^(.*?)\\{([^}]*) => ([^}]*)\\}(.*)$")
    private val FULL_RENAME = Regex("^(.+) => (.+)$")

    /** Returns (newPath, oldPath) — oldPath is null when the raw entry isn't a rename. */
    private fun resolveRenamePath(raw: String): Pair<String, String?> {
        val braceMatch = BRACE_RENAME.matchEntire(raw)
        if (braceMatch != null) {
            val prefix = braceMatch.groupValues[1]
            val oldPart = braceMatch.groupValues[2]
            val newPart = braceMatch.groupValues[3]
            val suffix = braceMatch.groupValues[4]
            val newPath = buildPath(prefix, newPart, suffix)
            val oldPath = buildPath(prefix, oldPart, suffix)
            return newPath to oldPath.takeIf { it != newPath }
        }

        val fullMatch = FULL_RENAME.matchEntire(raw)
        if (fullMatch != null) {
            return fullMatch.groupValues[2] to fullMatch.groupValues[1]
        }

        return raw to null
    }

    private fun buildPath(vararg segments: String): String =
        segments
            .map { it.trim('/') }
            .filter { it.isNotEmpty() }
            .joinToString("/")
}
