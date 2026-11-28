package no.f12.codenavigator.navigation.changedsince

import java.io.File

/**
 * The lines changed in each Kotlin/Java source file since a git ref, committed or not: the diff from the merge base
 * of the ref and HEAD to the working tree. Deleted files are left out (nothing left to point at).
 */
object GitChangedLines {

    private val HUNK = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@""")
    private val SOURCE = setOf("kt", "java")

    fun run(projectDir: File, ref: String): Map<String, Set<Int>> {
        val base = git(projectDir, "merge-base", GitRef.checked(ref), "HEAD").trim()
        return parse(git(projectDir, "diff", "-U0", "--no-color", base))
    }

    internal fun parse(diff: String): Map<String, Set<Int>> {
        val result = linkedMapOf<String, MutableSet<Int>>()
        var current: String? = null
        for (line in diff.lines()) {
            when {
                line.startsWith("+++ ") -> {
                    val path = line.removePrefix("+++ ").removePrefix("b/")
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

    private fun git(dir: File, vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        require(process.waitFor() == 0) { "git ${args.joinToString(" ")} failed: ${output.trim()}" }
        return output
    }
}
