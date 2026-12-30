package no.f12.codenavigator.config

import no.f12.codenavigator.config.ProjectConfig
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** A module finds cnav-config.json in itself or in the build it belongs to, never above that build. */
class CnavConfigLocationTest {

    @TempDir lateinit var dir: File

    private fun file(path: String, text: String = "") = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }
    private val config = """{"defaults":{"depth":"7"}}"""

    @Test
    fun `a gradle subproject uses the root's config`() {
        file("build/settings.gradle.kts"); file("build/cnav-config.json", config); file("build/app/build.gradle.kts")

        assertEquals("7", ProjectConfig.load(File(dir, "build/app")).applyDefaults(emptyMap())["depth"])
    }

    @Test
    fun `a maven module uses the parent's config, its own wins`() {
        file("m/pom.xml"); file("m/cnav-config.json", config); file("m/core/pom.xml")
        assertEquals(File(dir, "m/cnav-config.json"), CnavConfig.locate(File(dir, "m/core")))

        file("m/core/cnav-config.json", config)
        assertEquals(File(dir, "m/core/cnav-config.json"), CnavConfig.locate(File(dir, "m/core")))
    }

    @Test
    fun `a config outside the build is not used`() {
        file("cnav-config.json", config); file("p/pom.xml")
        assertEquals(null, CnavConfig.locate(File(dir, "p")))

        file("g/settings.gradle.kts"); file("g/sub/build.gradle.kts"); file("cnav-config.json", config)
        assertEquals(null, CnavConfig.locate(File(dir, "g/sub")))
    }
}
