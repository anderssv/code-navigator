package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File

/**
 * The files [scope] covers: those under a source root of that source set. The path a file has now decides, so its
 * history from before a move stays with it. A file outside every source root (a build file, a README) is in neither
 * source set, only in [Scope.ALL].
 */
internal fun List<GitCommit>.inScope(scope: Scope, sourceRoots: List<Pair<File, SourceSet>>, projectDir: File): List<GitCommit> {
    if (scope == Scope.ALL) return this
    val base = projectDir.absoluteFile.normalize().toPath()
    val innermostFirst = sourceRoots.map { (dir, sourceSet) -> dir.absoluteFile.normalize().toPath() to sourceSet }.sortedByDescending { it.first.nameCount }
    val currentPathOf = currentPaths()
    val covered = mutableMapOf<String, Boolean>()
    fun covers(path: String) = covered.getOrPut(currentPathOf[path] ?: path) {
        val file = base.resolve(currentPathOf[path] ?: path)
        innermostFirst.firstOrNull { (root, _) -> file.startsWith(root) }?.let { scope.matchesSourceSet(it.second) } ?: false
    }
    return mapNotNull { commit ->
        commit.files.filter { covers(it.path) }.takeIf { it.isNotEmpty() }?.let { commit.copy(files = it) }
    }
}

/**
 * Maps every historical path that was ever renamed away from to the final path it (transitively)
 * ended up at, so a file's revisions/churn aren't split across its old and new names.
 */
internal fun List<GitCommit>.currentPaths(): Map<String, String> {
    val renameEdges = mutableMapOf<String, String>()
    for (commit in this) {
        for (file in commit.files) {
            val from = file.renamedFrom ?: continue
            renameEdges[from] = file.path
        }
    }

    fun resolve(path: String): String {
        var current = path
        val seen = mutableSetOf<String>()
        while (seen.add(current)) {
            current = renameEdges[current] ?: break
        }
        return current
    }

    return renameEdges.keys.associateWith { resolve(it) }
}
