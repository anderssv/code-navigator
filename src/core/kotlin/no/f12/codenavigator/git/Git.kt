package no.f12.codenavigator.git

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The one way cnav runs git. Paths are printed unquoted (`core.quotePath=false`, so æøå survive), stderr is kept apart
 * from the output (warnings would otherwise be read as file names), and a hung git is stopped after [timeoutSeconds].
 */
object Git {

    fun run(dir: File, vararg args: String, timeoutSeconds: Long = 300): String {
        val stderr = File.createTempFile("cnav-git", ".err")
        try {
            val process = ProcessBuilder(listOf("git", "-c", "core.quotePath=false") + args)
                .directory(dir)
                .redirectError(stderr)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw RuntimeException("git ${args.joinToString(" ")} timed out after ${timeoutSeconds}s in $dir")
            }
            if (process.exitValue() != 0) {
                throw RuntimeException("git ${args.joinToString(" ")} failed (exit ${process.exitValue()}) in $dir: ${stderr.readText().trim()}")
            }
            return output
        } finally {
            stderr.delete()
        }
    }

    /** The commit where [ref] and HEAD meet: "changed since a ref" means changed on this branch, not on the ref's. */
    fun mergeBase(dir: File, ref: String): String = run(dir, "merge-base", ref, "HEAD").trim()

    /** Untracked files that aren't ignored or build output, relative to [dir] and limited to it. */
    fun untracked(dir: File): List<String> =
        run(dir, "ls-files", "--others", "--exclude-standard", "-z").split('\u0000').filter { it.isNotEmpty() && !isBuildOutput(it) }

    private val BUILD_OUTPUT_DIRS = listOf("build/", "target/", "bin/", ".gradle/", "out/", "node_modules/")

    /** A path (relative to the module) inside a build tool's output: not something anyone changed by hand. */
    fun isBuildOutput(path: String): Boolean = BUILD_OUTPUT_DIRS.any { path.startsWith(it) }
}
