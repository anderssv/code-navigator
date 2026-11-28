package no.f12.codenavigator.navigation.refactor

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Refactorings write each source file whole (temp file + atomic move) and leave nothing else behind. */
class SourceWriterTest {

    @TempDir lateinit var dir: File

    @Test
    fun `a write replaces the text and leaves no temp file`() {
        val file = File(dir, "a/Foo.kt").apply { parentFile.mkdirs(); writeText("old") }

        SourceWriter.write(file.path, "new")

        assertEquals("new", file.readText())
        assertEquals(listOf("Foo.kt"), file.parentFile.list()!!.toList())
    }

    @Test
    fun `a move writes the new text at the target and removes the source`() {
        val from = File(dir, "a/Foo.kt").apply { parentFile.mkdirs(); writeText("old") }

        SourceWriter.move(from.path, File(dir, "b/Foo.kt").path, "new")

        assertEquals(listOf("b/Foo.kt"), dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path }.toList())
        assertEquals("new", File(dir, "b/Foo.kt").readText())
    }
}
