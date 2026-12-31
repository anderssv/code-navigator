package no.f12.codenavigator.analysis

import no.f12.codenavigator.navigation.types.SourceSet
import no.f12.codenavigator.navigation.types.Scope
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileSizeScannerTest {

    private val testProjectSrc = File("test-project/src/main/kotlin")

    @Test
    fun `scans all source files in test-project`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN))

        assertEquals(50, result.size)
    }

    @Test
    fun `results are sorted by line count descending`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN))

        val lines = result.map { it.lines }
        assertEquals(lines.sortedDescending(), lines)
    }

    @Test
    fun `largest file is UserService`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN))

        assertEquals("com/example/services/UserService.kt", result[0].file)
        assertEquals(61, result[0].lines)
    }

    @Test
    fun `paths are relative to source root`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN))

        assertTrue(result.all { it.file.startsWith("com/example/") })
        assertTrue(result.none { it.file.contains("src/main/kotlin") })
    }

    @Test
    fun `top parameter limits results`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN), top = 3)

        assertEquals(3, result.size)
    }

    @Test
    fun `over parameter filters out small files`() {
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN), over = 30)

        assertTrue(result.all { it.lines > 30 })
        assertEquals(6, result.size)
    }

    @Test
    fun `empty source roots returns empty list`() {
        val result = FileSizeScanner.scan(emptyList())

        assertEquals(emptyList(), result)
    }

    @Test
    fun `nonexistent source root is skipped`() {
        val missing = File("test-project/src/test/kotlin")
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN, missing to SourceSet.MAIN))

        assertEquals(50, result.size)
    }

    @Test
    fun `non-source files are excluded`() {
        // test-project/src/main/kotlin only has .kt files,
        // but scanning the whole test-project/src would also include any non-kt files
        val result = FileSizeScanner.scan(listOf(testProjectSrc to SourceSet.MAIN))

        assertTrue(result.all { it.file.endsWith(".kt") || it.file.endsWith(".java") })
    }

    @Test
    fun `scope keeps the files of its source set`() {
        val roots = listOf(File("src/core/kotlin") to SourceSet.MAIN, File("src/test/kotlin") to SourceSet.TEST)
        fun files(scope: Scope) = FileSizeScanner.scan(roots, top = Int.MAX_VALUE, scope = scope).map { it.file }

        assertTrue(files(Scope.PROD).let { it.isNotEmpty() && it.none { f -> f.endsWith("Test.kt") } })
        assertTrue(files(Scope.TEST).any { it.endsWith("FileSizeScannerTest.kt") })
        assertEquals(files(Scope.ALL).size, files(Scope.PROD).size + files(Scope.TEST).size)
    }
}
