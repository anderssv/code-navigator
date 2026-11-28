package no.f12.codenavigator.navigation.changedsince

import no.f12.codenavigator.git.Git
import java.io.File

/**
 * The lines changed in each Kotlin/Java source file since a git ref, committed or not: the diff from the merge base
 * of the ref and HEAD to the working tree, plus untracked files (every line). Paths are relative to the directory and
 * limited to it. Deleted files are left out (nothing left to point at).
 */
object GitChangedLines {

    private val HUNK = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@""")
    private val SOURCE = setOf("kt", "java")

    fun run(projectDir: File, ref: String): Map<String, Set<Int>> {
        val base = Git.mergeBase(projectDir, GitRef.checked(ref))
        val diff = parse(Git.run(projectDir, "diff", "-U0", "--no-color", "--no-ext-diff", "--relative", "--src-prefix=a/", "--dst-prefix=b/", base))
        val untracked = Git.untracked(projectDir).filter { it.substringAfterLast('.') in SOURCE }.associateWith { path ->
            (1..File(projectDir, path).readLines().size.coerceAtLeast(1)).toSet()
        }
        return diff + untracked
    }

    internal fun parse(diff: String): Map<String, Set<Int>> {
        val result = linkedMapOf<String, MutableSet<Int>>()
        var current: String? = null
        for (line in diff.lines()) {
            when {
                line.startsWith("+++ ") -> {
                    // A name with a space ends in a tab; a name with a quote or backslash is still quoted.
                    val path = line.removePrefix("+++ ").trimEnd('\t').removeSurrounding("\"").removePrefix("b/")
                    current = path.takeIf { it != "/dev/null" && it.substringAfterLast('.') in SOURCE }
                }
                current != null -> HUNK.find(line)?.let { m ->
                    val start = m.groupValues[1].toInt()
                    val count = m.groupValues[2].ifEmpty { "1" }.toInt()
                    val lines = result.getOrPut(current) { mutableSetOf() }
                    if (count == 0) lines += start else lines += start until start + count
                }
            }
        }
        return result
    }
}
