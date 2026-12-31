package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.git.Git
import java.io.File
import java.time.LocalDate

object GitLogRunner {

    /** Commits on HEAD after [after] that touch [projectDir] and [scope] (see [inScope]), with paths relative to it. */
    fun run(projectDir: File, after: LocalDate, followRenames: Boolean = true, scope: Scope, sourceRoots: List<Pair<File, SourceSet>>): List<GitCommit> {
        // A repository without commits has no history; git log fails on it instead of printing nothing.
        if (runCatching { Git.run(projectDir, "rev-parse", "--verify", "-q", "HEAD") }.isFailure && Git.run(projectDir, "rev-parse", "--git-dir").isNotBlank()) return emptyList()
        val output = Git.run(projectDir, *buildCommand(after, followRenames).drop(1).toTypedArray())

        return GitLogParser.filterBuildOutput(GitLogParser.parse(output)).inScope(scope, sourceRoots, projectDir)
    }

    internal fun buildCommand(after: LocalDate, followRenames: Boolean = true): List<String> =
        buildList {
            add("git")
            add("log")
            add("--numstat")
            add("--date=short")
            add("--pretty=format:--%h--%ad--%aN")
            if (followRenames) {
                add("-M")
            } else {
                add("--no-renames")
            }
            add("--after=$after")
            // This module's history on the current branch, with paths from the module: not every branch and stash,
            // and not the other modules of the repository.
            add("--relative")
            add("--")
            add(".")
        }
}
