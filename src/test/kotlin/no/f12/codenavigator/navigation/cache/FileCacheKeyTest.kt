package no.f12.codenavigator.navigation.cache

import no.f12.codenavigator.navigation.bytecode.ScanResult
import no.f12.codenavigator.navigation.relations.callgraph.CallGraphCache
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileCacheKeyTest {

    @TempDir
    lateinit var dir: File

    /** Caches the names of the directories it was built from, and counts its builds. */
    private class DirNamesCache : FileCache<String>() {
        var builds = 0
        override fun write(cacheFile: File, data: String) = writeLines(cacheFile) { it.write(data) }
        override fun read(cacheFile: File): String = cacheFile.readText()
        override fun build(classDirectories: List<File>): ScanResult<String> {
            builds++
            return ScanResult(classDirectories.joinToString(",") { it.name }, emptyList())
        }
    }

    private fun classDir(name: String) = File(dir, name).apply { mkdirs(); File(this, "A.class").writeText("x") }

    @Test
    fun `tasks reading different class sets never share or overwrite each other's cache`() {
        val cache = DirNamesCache()
        val file = File(dir, "cnav/graph.cache")
        val main = classDir("main")
        val test = classDir("test")

        assertEquals("main", cache.getOrBuild(file, listOf(main)).data)
        assertEquals("main,test", cache.getOrBuild(file, listOf(main, test)).data)
        assertEquals("main", cache.getOrBuild(file, listOf(main)).data)
        assertEquals(2, cache.builds, "the second main-only read must come from its own cache")
    }

    @Test
    fun `the cache's time is when the scan started, so a class compiled during the scan makes it stale`() {
        val cache = DirNamesCache()
        val main = classDir("main")
        val before = System.currentTimeMillis()

        cache.getOrBuild(File(dir, "cnav/graph.cache"), listOf(main))

        val written = File(dir, "cnav").listFiles()!!.single { it.extension == "cache" }
        assertTrue(written.lastModified() <= before + 1000, "cache time ${written.lastModified()} is after the scan started ($before)")
    }

    @Test
    fun `concurrent writes never leave a half-written cache or a temp file behind`() {
        val cache = DirNamesCache()
        val file = File(dir, "concurrent.cache")
        val contents = (1..8).map { n -> "writer-$n-" + "x".repeat(20_000) }
        val pool = Executors.newFixedThreadPool(8)
        repeat(5) { contents.forEach { c -> pool.submit { cache.write(file, c) } } }
        pool.shutdown()
        pool.awaitTermination(30, TimeUnit.SECONDS)

        assertTrue(file.readText() in contents, "cache holds a mix of writes")
        assertEquals(listOf("concurrent.cache"), dir.list()!!.toList())
    }

    @Test
    fun `a call graph built with test classes is not read back by a prod-only task`() {
        val main = File("test-project/build/classes/kotlin/main")
        val test = File("test-project/build/classes/kotlin/test")
        val file = File(dir, CallGraphCache.FILE_NAME)

        CallGraphCache.getOrBuildTagged(file, listOf(main to SourceSet.MAIN, test to SourceSet.TEST))
        val prodOnly = CallGraphCache.getOrBuild(file, listOf(main)).data

        assertTrue(ClassName("com.example.variants.position.PersonUserTest") !in prodOnly.projectClasses())
    }

    @Test
    fun `an empty test class directory doesn't make the call graph rebuild every run`() {
        val main = File("test-project/build/classes/kotlin/main")
        val emptyTest = File(dir, "empty-test").apply { mkdirs() }
        val file = File(dir, CallGraphCache.FILE_NAME)
        val tagged = listOf(main to SourceSet.MAIN, emptyTest to SourceSet.TEST)

        CallGraphCache.getOrBuildTagged(file, tagged)
        val firstWrite = dir.listFiles()!!.single { it.name.startsWith("call-graph") }.lastModified()
        Thread.sleep(1100)
        CallGraphCache.getOrBuildTagged(file, tagged)

        assertEquals(firstWrite, dir.listFiles()!!.single { it.name.startsWith("call-graph") }.lastModified())
    }
}
