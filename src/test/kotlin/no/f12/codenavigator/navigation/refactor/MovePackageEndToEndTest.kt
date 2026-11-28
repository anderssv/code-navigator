package no.f12.codenavigator.navigation.refactor

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A whole package moved the way move-package asks for it (one request per class, plus the file facade), written to
 * disk: a facade, a file with two classes and a plain class, all used from one consumer.
 */
class MovePackageEndToEndTest {

    @TempDir lateinit var src: File

    private fun write(path: String, text: String) = File(src, path).apply { parentFile.mkdirs() }.writeText(text)
    private fun read(path: String) = File(src, path).readText()

    private fun movePackage(vararg classes: String): List<MoveClassResult> {
        write("old/Util.kt", "package old\n\nfun util() = 1\n")
        write("old/Pair.kt", "package old\n\nclass A\n\nclass B\n")
        write("old/Single.kt", "package old\n\nclass Single\n")
        write("app/Use.kt", "package app\n\nimport old.A\nimport old.B\nimport old.Single\nimport old.util\n\nfun use() = listOf(util(), A(), B(), Single())\n")
        return MoveClassRewriter.moveBatch(listOf(src), classes.map { BatchMoveRequest("old.$it", "new.$it") }, preview = false)
    }

    @Test
    fun `every file moves and the consumer keeps every edit`() {
        val results = movePackage("UtilKt", "A", "B", "Single")

        assertEquals(emptyList(), results.mapNotNull { it.error })
        assertEquals(emptyList(), File(src, "old").listFiles().orEmpty().map { it.name })
        for (f in listOf("Util.kt", "Pair.kt", "Single.kt")) assertTrue(read("new/$f").startsWith("package new\n"), f)
        val use = read("app/Use.kt")
        assertTrue("old." !in use, use)
        for (i in listOf("new.A", "new.B", "new.Single", "new.util")) assertTrue("import $i\n" in use, "$i missing:\n$use")
    }

    @Test
    fun `a file with two classes is still refused when only one of them is moved`() {
        val results = movePackage("A")

        assertTrue(results.single().error != null)
        assertTrue(File(src, "old/Pair.kt").exists())
    }

    @Test
    fun `when one move fails nothing is written, and the others say so`() {
        val results = movePackage("A", "Single")

        assertTrue(File(src, "old/Single.kt").exists() && !File(src, "new").exists(), "half moved")
        assertTrue(results[1].warnings.any { "Nothing was written" in it }, "${results[1].warnings}")
    }

    @Test
    fun `two moves onto the same file are refused, not one overwriting the other`() {
        write("x/Same.kt", "package x\n\nclass Same\n")
        write("y/Same.kt", "package y\n\nclass Same\n")

        val results = MoveClassRewriter.moveBatch(listOf(src), listOf(BatchMoveRequest("x.Same", "z.Same"), BatchMoveRequest("y.Same", "z.Same")), preview = false)

        assertTrue(results.all { it.error != null }, "${results.map { it.error }}")
        assertTrue(File(src, "x/Same.kt").exists() && File(src, "y/Same.kt").exists())
    }
}
