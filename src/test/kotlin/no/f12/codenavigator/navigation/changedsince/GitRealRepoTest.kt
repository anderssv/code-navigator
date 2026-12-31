package no.f12.codenavigator.navigation.changedsince

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.analysis.GitLogRunner
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The git runners against a real repository with two modules (`app`, `other`), run from `app`. Since the tag `base`:
 * a committed change, files with non-ASCII and space in the name, an uncommitted change, an untracked file, and a
 * change in the other module.
 */
class GitRealRepoTest {

    @TempDir lateinit var repo: File
    private val app get() = File(repo, "app")
    private val changed = setOf("src/A.kt", "src/æøå.kt", "src/a b.kt", "src/C.kt", "src/New.kt")

    @BeforeTest
    fun repo() {
        git("init", "-q"); git("config", "user.email", "t@t"); git("config", "user.name", "T"); git("config", "commit.gpgSign", "false")
        write("app/src/A.kt", "class A\n"); write("app/src/C.kt", "class C\n"); write("other/B.kt", "class B\n")
        git("add", "."); git("commit", "-qm", "base"); git("tag", "base")
        write("app/src/A.kt", "class A\nclass A2\n"); write("app/src/æøå.kt", "class Æ\n"); write("app/src/a b.kt", "class Ab\n")
        write("other/B.kt", "class B\nclass B2\n")
        git("add", "."); git("commit", "-qm", "work")
        write("app/src/C.kt", "class C\nclass C2\n"); write("app/src/New.kt", "class New\n")
    }

    @Test
    fun `changed-since lists the module's files changed since the ref, committed or not, as paths from the module`() {
        assertEquals(changed, GitDiffRunner.run(app, "base").toSet())
    }

    @Test
    fun `impact's changed lines cover the same files`() {
        assertEquals(changed, GitChangedLines.run(app, "base").keys)
        assertEquals(setOf(2), GitChangedLines.run(app, "base")["src/A.kt"])
    }

    @Test
    fun `history is the module's own, with paths from the module`() {
        val paths = GitLogRunner.run(app, LocalDate.of(2000, 1, 1), scope = Scope.ALL, sourceRoots = emptyList()).flatMap { c -> c.files.map { it.path } }.toSet()

        assertEquals(setOf("src/A.kt", "src/C.kt", "src/æøå.kt", "src/a b.kt"), paths)
    }

    @Test
    fun `an unknown ref or a directory outside git is a clear error`(@TempDir outside: File) {
        assertTrue(assertFailsWith<RuntimeException> { GitDiffRunner.run(app, "nope") }.message!!.contains("nope"))
        assertTrue(assertFailsWith<RuntimeException> { GitChangedLines.run(outside, "base") }.message!!.contains("not a git repository"))
    }

    private fun write(path: String, text: String) = File(repo, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun git(vararg args: String) {
        val p = ProcessBuilder(listOf("git") + args).directory(repo).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "git ${args.toList()}: $out" }
    }

    @Test
    fun `untracked build output is not a change`() {
        write("app/build/classes/X.class", "x"); write("app/target/Y.class", "y"); write("app/.gradle/z.bin", "z")

        assertEquals(changed, GitDiffRunner.run(app, "base").toSet())
    }
}
