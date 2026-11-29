package no.f12.codenavigator.config

import java.io.File

/** How both build tools read a path option (plan-file, baseline, html): relative to the project, absolute as given. */
object ProjectPaths {
    fun resolve(projectDir: File, path: String): File = File(path).takeIf { it.isAbsolute } ?: File(projectDir, path)
}
