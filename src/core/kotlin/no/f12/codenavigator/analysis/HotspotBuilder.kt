package no.f12.codenavigator.analysis

import java.io.File

data class Hotspot(
    val file: String,
    val revisions: Int,
    val totalChurn: Int,
)

object HotspotBuilder {

    /**
     * @param projectDir when provided, a file is only included if it still exists on disk at its
     * final (most-recently-renamed-to) path — otherwise deleted files and stale intermediate rename
     * names would show up alongside their still-existing successor.
     */
    fun build(
        commits: List<GitCommit>,
        minRevs: Int = 1,
        /** How many files to keep. No default: per-package numbers need them all, a hotspot list only the top. */
        top: Int,
        projectDir: File? = null,
    ): List<Hotspot> {
        val canonicalPathOf = commits.currentPaths()
        val fileStats = mutableMapOf<String, MutablePair>()

        for (commit in commits) {
            for (file in commit.files) {
                val canonical = canonicalPathOf[file.path] ?: file.path
                val stats = fileStats.getOrPut(canonical) { MutablePair(0, 0) }
                stats.revisions++
                stats.churn += file.added + file.deleted
            }
        }

        return fileStats
            .filter { (path, stats) -> stats.revisions >= minRevs && (projectDir == null || File(projectDir, path).exists()) }
            .map { (file, stats) -> Hotspot(file, stats.revisions, stats.churn) }
            .sortedByDescending { it.revisions }
            .take(top)
    }

    private class MutablePair(var revisions: Int, var churn: Int)
}
