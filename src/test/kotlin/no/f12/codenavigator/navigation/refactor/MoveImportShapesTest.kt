package no.f12.codenavigator.navigation.refactor

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every way a file can import or declare the moved class is rewritten. Moves `old.Single` to `new`, in preview. */
class MoveImportShapesTest {

    @TempDir lateinit var src: File

    private val single = "package old\n\nclass Single {\n    class Inner\n    companion object { const val X = 1 }\n}\n"

    private fun consumerAfterMove(consumer: String, singleText: String = single): String {
        File(src, "old").mkdirs(); File(src, "app").mkdirs()
        File(src, "old/Single.kt").writeText(singleText)
        File(src, "old/Other.kt").writeText("package old\n\nclass Other\n")
        File(src, "app/Use.kt").writeText(consumer)
        val result = MoveClassRewriter.move(listOf(src), "old.Single", "new.Single", preview = true)
        assertEquals(null, result.error)
        return result.changes.firstOrNull { it.filePath.endsWith("Use.kt") }?.after ?: consumer
    }

    @Test
    fun `a star import gets an import of the moved class`() {
        val after = consumerAfterMove("package app\n\nimport old.*\n\nfun f() = Single() to Other()\n")

        assertTrue("import new.Single\n" in after && "import old.*\n" in after, after)
    }

    @Test
    fun `an aliased import keeps its alias`() {
        val after = consumerAfterMove("package app\n\nimport old.Single as S\n\nfun f() = S()\n")

        assertTrue("import new.Single as S\n" in after, after)
    }

    @Test
    fun `nested class and companion member imports move with it`() {
        val after = consumerAfterMove("package app\n\nimport old.Single.Inner\nimport old.Single.Companion.X\n\nfun f() = Inner() to X\n")

        assertTrue("import new.Single.Inner\n" in after && "import new.Single.Companion.X\n" in after, after)
    }

    @Test
    fun `a package line with a semicolon or a comment is rewritten`() {
        for (decl in listOf("package old;", "package old // the old one")) {
            File(src, "new/Single.kt").delete()
            val result = run {
                consumerAfterMove("package app\n\nfun f() = 1\n", single.replace("package old", decl))
                MoveClassRewriter.move(listOf(src), "old.Single", "new.Single", preview = true)
            }
            val moved = result.changes.first { it.filePath.endsWith("Single.kt") }.after
            assertTrue(moved.startsWith("package new"), "$decl -> $moved")
        }
    }
}
