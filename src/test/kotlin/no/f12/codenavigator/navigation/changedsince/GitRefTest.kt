package no.f12.codenavigator.navigation.changedsince

import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A ref from the user must never reach git as an option: `--output=<file>` makes `git diff` write that file. */
class GitRefTest {

    @TempDir
    lateinit var dir: File

    private val written get() = File(dir, "written.txt")

    @Test
    fun `changed-since rejects a ref that git would read as an option, before running git`() {
        val e = assertFailsWith<IllegalArgumentException> { GitDiffRunner.run(dir, "--output=${written.path}") }

        assertTrue(e.message!!.contains("--output"), e.message)
        assertFalse(written.exists())
    }

    @Test
    fun `impact's changed-since rejects it too`() {
        assertFailsWith<IllegalArgumentException> { GitChangedLines.run(dir, "--output=${written.path}") }
        assertFalse(written.exists())
    }

    @Test
    fun `ordinary refs pass`() {
        for (ref in listOf("main", "origin/main", "v0.2.1", "HEAD~3", "a1b2c3d", "feature/x-y")) {
            assertEquals(ref, GitRef.checked(ref))
        }
    }
}
