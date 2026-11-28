package no.f12.codenavigator.navigation.cache

import no.f12.codenavigator.navigation.bytecode.ScanResult
import no.f12.codenavigator.navigation.cache.CacheFreshness
import java.io.BufferedWriter
import java.io.File

abstract class FileCache<T> {

    protected val FIELD_SEPARATOR = "\t"

    abstract fun write(cacheFile: File, data: T)
    abstract fun read(cacheFile: File): T
    protected abstract fun build(classDirectories: List<File>): ScanResult<T>

    fun isFresh(cacheFile: File, classDirectories: List<File>): Boolean =
        CacheFreshness.isFresh(cacheFile, classDirectories)

    fun getOrBuild(cacheFile: File, classDirectories: List<File>): ScanResult<T> =
        getOrBuildKeyed(keyed(cacheFile, classDirectories.map { it.absolutePath }), classDirectories) { build(classDirectories) }

    /**
     * Reads [file] when it is fresh for [classDirectories], otherwise runs [build] and writes it. The cache's time is
     * set to when the scan started, so a class compiled during the scan makes it stale.
     */
    protected fun getOrBuildKeyed(file: File, classDirectories: List<File>, build: () -> ScanResult<T>): ScanResult<T> {
        if (isFresh(file, classDirectories)) {
            try {
                return ScanResult(read(file), emptyList())
            } catch (_: Exception) {
                file.delete()
            }
        }
        val started = System.currentTimeMillis()
        val result = build()
        write(file, result.data)
        file.setLastModified(started)
        return result
    }

    /**
     * [cacheFile] with a short hash of what it is built from in its name (`call-graph-v3-1a2b3c4d.cache`). Freshness is
     * only a timestamp check, so tasks reading different class sets (prod only vs prod and test) must never share a
     * file: one would read the other's graph, and they would keep overwriting each other.
     */
    protected fun keyed(cacheFile: File, parts: List<String>): File {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(parts.sorted().joinToString("\n").toByteArray())
        val hash = digest.take(4).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        val base = cacheFile.name.removeSuffix(".cache")
        return File(cacheFile.parentFile, "$base-$hash.cache")
    }

    protected fun writeLines(cacheFile: File, writeContent: (BufferedWriter) -> Unit) {
        CacheFreshness.atomicWrite(cacheFile) { file ->
            file.bufferedWriter().use(writeContent)
        }
    }

    protected fun <R> readLines(cacheFile: File, parseLine: (List<String>) -> R): List<R> =
        cacheFile.useLines { lines ->
            lines
                .filter { it.isNotBlank() }
                .map { parseLine(it.split(FIELD_SEPARATOR)) }
                .toList()
        }
}
