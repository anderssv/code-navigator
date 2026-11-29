package no.f12.codenavigator.registry

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Kotlin compiler the Gradle worker loads must be the one core is compiled and tested against (and Maven ships). */
class CompilerVersionSyncTest {

    private fun version(file: String, pattern: String) =
        Regex(pattern).find(File(file).readText())?.groupValues?.get(1) ?: error("no compiler version in $file")

    @Test
    fun `gradle worker, gradle build and maven build use the same kotlin compiler`() {
        val build = version("build.gradle.kts", """compileOnly\("org.jetbrains.kotlin:kotlin-compiler-embeddable:([^"]+)"\)""")
        val worker = version("src/gradle/kotlin/no/f12/codenavigator/gradle/CodeNavigatorPlugin.kt", """KOTLIN_COMPILER_VERSION = "([^"]+)"""")
        val maven = version("pom.xml", """<artifactId>kotlin-compiler-embeddable</artifactId>\s*<version>([^<]+)</version>""")

        assertEquals(build, worker, "Gradle worker")
        assertEquals(build, maven, "Maven plugin")
    }
}
