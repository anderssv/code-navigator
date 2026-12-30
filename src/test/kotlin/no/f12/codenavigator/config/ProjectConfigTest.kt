package no.f12.codenavigator.config

import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProjectConfigTest {

    @TempDir
    lateinit var tempDir: Path

    private fun projectWith(json: String): File {
        tempDir.resolve("cnav-config.json").toFile().writeText(json)
        return tempDir.toFile()
    }

    @Test
    fun `no config file is an empty config`() {
        assertEquals(ProjectConfig.EMPTY, ProjectConfig.load(tempDir.toFile()))
    }

    @Test
    fun `one read gives the defaults, the rings section and the effects`() {
        val config = ProjectConfig.load(
            projectWith(
                """{"defaults": {"format": "llm", "scope": "prod", "include-external": true, "exclude-annotated": ["A", "B"]},
                    "rings": {"compositionRoots": ["com.x.Context"]},
                    "effects": {"Signing": ["*.SignatureService.sign"]}}""",
            ),
        )

        assertEquals(mapOf("format" to "llm", "scope" to "prod", "include-external" to "true", "exclude-annotated" to "A,B"), config.defaults)
        assertEquals(listOf("com.x.Context"), config.rings.compositionRoots)
        assertEquals(mapOf("Signing" to listOf("*.SignatureService.sign")), config.effects)
    }

    @Test
    fun `explicit properties win over the defaults`() {
        val config = ProjectConfig(defaults = mapOf("format" to "llm", "scope" to "prod"))

        assertEquals(mapOf("format" to "llm", "scope" to "test"), config.applyDefaults(mapOf("scope" to "test")))
        assertEquals(mapOf("format" to "text"), ProjectConfig.EMPTY.applyDefaults(mapOf("format" to "text")))
    }

    @Test
    fun `a bad file fails once, naming the file`() {
        val dir = projectWith("""{"rings": {"compositionRoots": ["a"]}, "hints": {}}""")

        val error = assertFailsWith<IllegalArgumentException> { ProjectConfig.load(dir) }

        assertTrue(error.message!!.contains("cnav-config.json"), error.message)
        assertTrue(error.message!!.contains("hints"), error.message)
    }

    @Test
    fun `a file that is not json fails naming the file`() {
        val error = assertFailsWith<IllegalArgumentException> { ProjectConfig.load(projectWith("{not json")) }

        assertTrue(error.message!!.contains("cnav-config.json"), error.message)
    }
}
