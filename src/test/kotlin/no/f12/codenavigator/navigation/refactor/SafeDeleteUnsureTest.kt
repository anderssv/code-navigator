package no.f12.codenavigator.navigation.refactor

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * safe-delete must refuse whenever a usage can't be ruled out: it deletes code. Fixtures: test-project
 * variants/safedelete/Unsure.kt and ThroughSubclass.kt. Always preview, so the fixtures are never changed.
 */
class SafeDeleteUnsureTest {

    private val src = File("test-project/src/main/kotlin")
    private val classes = File("test-project/build/classes/kotlin/main")
    private val pkg = "com.example.variants.safedelete"

    private fun delete(cls: String, method: String, classDirs: List<File> = listOf(classes)) =
        SafeDeleteRewriter.delete(listOf(src), classDirs, "$pkg.$cls", method, preview = true)

    private fun assertRefused(result: SafeDeleteResult, reasonContains: String) {
        assertFalse(result.deleted, "deleted: ${result.changes.map { it.filePath }}")
        assertTrue(result.reason!!.contains(reasonContains), result.reason)
    }

    @Test
    fun `a method another method of its own class calls is in use`() {
        val result = delete("SelfUser", "helper")

        assertRefused(result, "usage")
        assertEquals(listOf("run"), result.usages.map { it.callerMethod })
    }

    @Test
    fun `a method called through a subclass is in use`() {
        assertRefused(delete("SharedBase", "shared"), "usage")
    }

    @Test
    fun `an override is not deleted`() {
        assertRefused(delete("PoliteGreeter", "greet"), "overrides")
    }

    @Test
    fun `an interface method that is called or implemented is not deleted`() {
        assertRefused(delete("Greeter", "greet"), "Cannot delete")
    }

    @Test
    fun `overloads are refused instead of deleting whichever comes first`() {
        assertRefused(delete("Overloaded", "pick"), "overload")
    }

    @Test
    fun `no compiled classes is a refusal, not 'no usages'`(@TempDir empty: File) {
        assertRefused(delete("SelfUser", "helper", listOf(empty)), "compiled classes")
    }

    @Test
    fun `a method nothing uses is still deleted`() {
        val result = delete("SelfUser", "run")

        assertTrue(result.deleted, result.reason)
    }

    @Test
    fun `the usages survive the trip back from the Gradle worker`() {
        val result = delete("SelfUser", "helper")

        fun sites(r: SafeDeleteResult) = r.usages.map { Triple(it.callerClass, it.callerMethod, it.sourceFile) }

        assertTrue(result.usages.isNotEmpty())
        assertEquals(sites(result), sites(SafeDeleteResult.fromJson(result.toJson())))
    }

    @Test
    fun `a method nobody uses in an object is found and deleted`() {
        val result = delete("Registry", "unusedLookup")

        assertTrue(result.deleted, result.reason)
    }
}
