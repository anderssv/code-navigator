package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.Scope
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CommitScopeTest {

    private val project = File("/work/shop")
    private val roots = listOf(
        File(project, "src/main/kotlin") to SourceSet.MAIN,
        File(project, "src/test/kotlin") to SourceSet.TEST,
    )

    private fun commit(vararg files: FileChange) = GitCommit("abc", LocalDate.of(2026, 1, 1), "A", files.toList())
    private fun changed(path: String, from: String? = null) = FileChange(1, 0, path, renamedFrom = from)
    private fun List<GitCommit>.paths(scope: Scope, roots: List<Pair<File, SourceSet>> = this@CommitScopeTest.roots) =
        inScope(scope, roots, project).map { c -> c.files.map { it.path } }

    private val mixed = listOf(
        commit(changed("src/main/kotlin/A.kt"), changed("src/test/kotlin/ATest.kt"), changed("README.md")),
        commit(changed("src/test/kotlin/ATest.kt")),
    )

    @Test
    fun `all keeps everything, also files outside the source roots`() {
        assertEquals(mixed, mixed.inScope(Scope.ALL, roots, project))
    }

    @Test
    fun `prod and test keep the files under their own source roots, and drop commits with none`() {
        assertEquals(listOf(listOf("src/main/kotlin/A.kt")), mixed.paths(Scope.PROD))
        assertEquals(listOf(listOf("src/test/kotlin/ATest.kt"), listOf("src/test/kotlin/ATest.kt")), mixed.paths(Scope.TEST))
    }

    @Test
    fun `a root whose name starts like another is not inside it`() {
        val commits = listOf(commit(changed("src/main/kotlin2/A.kt")))

        assertEquals(emptyList(), commits.paths(Scope.PROD))
    }

    @Test
    fun `the innermost source root decides`() {
        val nested = listOf(File(project, "src") to SourceSet.MAIN, File(project, "src/test") to SourceSet.TEST)

        assertEquals(listOf(listOf("src/A.kt")), listOf(commit(changed("src/A.kt"), changed("src/test/ATest.kt"))).paths(Scope.PROD, nested))
    }

    @Test
    fun `a moved file keeps its history in the scope it has now`() {
        val commits = listOf(
            commit(changed("src/main/kotlin/A.kt", from = "core/A.kt")),
            commit(changed("core/A.kt")),
        )

        assertEquals(listOf(listOf("src/main/kotlin/A.kt"), listOf("core/A.kt")), commits.paths(Scope.PROD))
        assertEquals(2, HotspotBuilder.build(commits.inScope(Scope.PROD, roots, project), top = 5).single().revisions)
    }

    @Test
    fun `a commit too large for change coupling stays too large when scope leaves files out`() {
        val big = commit(changed("src/main/kotlin/A.kt"), changed("src/main/kotlin/B.kt"), changed("src/test/kotlin/ATest.kt"))

        fun pairs(max: Int) = ChangeCouplingBuilder.build(listOf(big).inScope(Scope.PROD, roots, project), minSharedRevs = 1, minCoupling = 1, maxChangesetSize = max).size

        assertEquals(0, pairs(max = 2))
        assertEquals(1, pairs(max = 3))
    }
}
