package no.f12.codenavigator.navigation.refactor

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which file `--from-file` names: whole path segments only, and never a guess between several. */
class MoveFilePathMatchTest {

    @TempDir lateinit var src: File

    private fun write(path: String, text: String) = File(src, path).apply { parentFile.mkdirs() }.writeText(text)
    private fun move(from: String) = MoveFileRewriter.move(listOf(src), from, "c", preview = true)

    @Test
    fun `a file name doesn't match a longer name that ends with it`() {
        write("b/UserService.kt", "package b\n\nclass UserService\n")

        val result = move("Service.kt")

        assertTrue(result.error != null && result.changes.isEmpty(), "moved ${result.movedFilePath}")
    }

    @Test
    fun `the file whose name matches is picked over one that only ends with it`() {
        write("b/UserService.kt", "package b\n\nclass UserService\n")
        write("a/Service.kt", "package a\n\nclass Service\n")

        assertEquals("a/Service.kt", move("Service.kt").movedFilePath?.removePrefix(src.path + "/"))
    }

    @Test
    fun `several files matching is an error listing them`() {
        write("a/Service.kt", "package a\n\nclass Service\n")
        write("b/Service.kt", "package b\n\nclass Service\n")

        val error = move("Service.kt").error

        assertTrue(error != null && "a/Service.kt" in error && "b/Service.kt" in error, error)
    }
}
