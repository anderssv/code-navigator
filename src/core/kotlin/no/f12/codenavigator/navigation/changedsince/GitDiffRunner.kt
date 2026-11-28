package no.f12.codenavigator.navigation.changedsince

import no.f12.codenavigator.git.Git
import java.io.File

/**
 * Files changed since a git ref, relative to [run]'s directory and limited to it: from the merge base of the ref and
 * HEAD to the working tree, so uncommitted changes count, plus untracked files. The same meaning as [GitChangedLines].
 */
object GitDiffRunner {

    fun run(projectDir: File, ref: String): List<String> {
        val base = Git.mergeBase(projectDir, GitRef.checked(ref))
        val changed = Git.run(projectDir, *buildCommand(base).drop(1).toTypedArray()).split('\u0000').filter { it.isNotEmpty() }
        return (changed + Git.untracked(projectDir)).distinct()
    }

    internal fun buildCommand(base: String): List<String> =
        listOf("git", "diff", "--name-only", "--relative", "--no-ext-diff", "-z", base)
}
