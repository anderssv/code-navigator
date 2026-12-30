package no.f12.codenavigator.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Real Gradle builds of a copy of test-project-maven's sources with this build's plugin: option wiring, the worker
 * classloader with the Kotlin compiler (refactorings), exit codes and the configuration cache. Run with `gradleTest`.
 */
@Tag("gradle")
class GradleTasksEndToEndTest {

    @TempDir lateinit var project: File

    private val repoRoot = File(System.getProperty("cnav.repoRoot") ?: ".")

    private fun setUp() {
        File(repoRoot, "test-project-maven/src").copyRecursively(File(project, "src"))
        File(project, "settings.gradle.kts").writeText("rootProject.name = \"e2e\"\n")
        File(project, "build.gradle.kts").writeText(
            """
            plugins {
                kotlin("jvm") version "2.2.0"
                id("no.f12.code-navigator")
            }
            kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
            java { targetCompatibility = JavaVersion.VERSION_17 }
            repositories { mavenCentral() }
            dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2") }
            """.trimIndent(),
        )
    }

    private fun gradle(vararg args: String) = GradleRunner.create().withProjectDir(project).withPluginClasspath()
        .withArguments(*args, "--stacktrace")

    private fun BuildResult.text() = output

    @Test
    fun `a query and a refactoring run through the real tasks`() {
        setUp()

        val callers = gradle("cnavFindCallers", "--pattern=AuditService.auditUser", "--format=llm").build()
        assertTrue("UserRoute.handleDeactivate" in callers.text(), callers.text())

        val moved = gradle("cnavMoveClass", "--from=com.example.services.AuditService", "--to=com.example.audit.AuditService").build()
        assertTrue(File(project, "src/main/kotlin/com/example/audit/AuditService.kt").exists(), moved.text())
        assertTrue(!File(project, "src/main/kotlin/com/example/services/AuditService.kt").exists(), moved.text())
        gradle("compileKotlin", "compileTestKotlin").build()
    }

    @Test
    fun `a refused refactoring fails the build`() {
        setUp()

        val refused = gradle("cnavSafeDelete", "--pattern=com.example.services.AuditService.auditUser").buildAndFail()

        assertTrue("Cannot delete" in refused.text(), refused.text())
    }

    @Test
    fun `with the configuration cache on, tasks still run instead of failing the build`() {
        setUp()
        File(project, "gradle.properties").writeText("org.gradle.configuration-cache=true\n")

        val run = gradle("cnavFindCallers", "--pattern=AuditService.auditUser").build()

        assertTrue("UserRoute.handleDeactivate" in run.text(), run.text())
    }

    @Test
    fun `move-package moves the package and the project still compiles`() {
        setUp()

        val run = gradle("cnavMovePackage", "--from-package=com.example.services", "--to-package=com.example.app").build()

        assertTrue(File(project, "src/main/kotlin/com/example/app/AuditService.kt").exists(), run.text())
        assertTrue(File(project, "src/main/kotlin/com/example/services").listFiles().orEmpty().isEmpty(), run.text())
        gradle("compileKotlin", "compileTestKotlin").build()
    }

    @Test
    fun `rename-method renames the method and its callers and the project still compiles`() {
        setUp()

        val run = gradle("cnavRenameMethod", "--pattern=com.example.services.AuditService.auditUser", "--new-name=recordUser").build()

        assertTrue("WARNING" !in run.text(), run.text())
        assertTrue("fun recordUser" in File(project, "src/main/kotlin/com/example/services/AuditService.kt").readText(), run.text())
        gradle("compileKotlin", "compileTestKotlin").build()
    }

    @Test
    fun `rename-property renames the property everywhere and the project still compiles`() {
        setUp()

        val run = gradle("cnavRenameProperty", "--target-class=com.example.domain.User", "--property=email", "--new-name=emailAddress").build()

        assertTrue("WARNING" !in run.text(), run.text())
        assertTrue("emailAddress" in File(project, "src/main/kotlin/com/example/domain/Domain.kt").readText(), run.text())
        gradle("compileKotlin", "compileTestKotlin").build()
    }

    @Test
    fun `rename-param renames the parameter and its named arguments and the project still compiles`() {
        setUp()

        val run = gradle("cnavRenameParam", "--target-class=com.example.services.AuditService", "--method=auditUser", "--param=userId", "--new-name=accountId").build()

        assertTrue("accountId" in File(project, "src/main/kotlin/com/example/services/AuditService.kt").readText(), run.text())
        gradle("compileKotlin", "compileTestKotlin").build()
    }

    private fun multiModule() {
        val common = """
            kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
            java { targetCompatibility = JavaVersion.VERSION_17 }
            repositories { mavenCentral() }
        """.trimIndent()
        File(project, "settings.gradle.kts").writeText("rootProject.name = \"mm\"\ninclude(\"lib\", \"app\")\n")
        File(project, "build.gradle.kts").writeText("plugins {\n    kotlin(\"jvm\") version \"2.2.0\" apply false\n    id(\"no.f12.code-navigator\")\n}\n")
        File(project, "lib").mkdirs(); File(project, "app").mkdirs()
        File(project, "lib/build.gradle.kts").writeText("plugins {\n    kotlin(\"jvm\")\n    id(\"no.f12.code-navigator\")\n}\n$common\n")
        File(project, "app/build.gradle.kts").writeText("plugins {\n    kotlin(\"jvm\")\n    id(\"no.f12.code-navigator\")\n}\n$common\ndependencies { implementation(project(\":lib\")) }\n")
        File(project, "lib/src/main/kotlin/lib/Greeter.kt").apply { parentFile.mkdirs() }.writeText("package lib\n\nclass Greeter { fun greet() = \"hi\" }\n")
        File(project, "app/src/main/kotlin/app/Main.kt").apply { parentFile.mkdirs() }.writeText("package app\n\nfun main() = println(lib.Greeter().greet())\n")
    }

    @Test
    fun `a rename in one module updates the modules that use it, from the module or the aggregator root`() {
        multiModule()

        gradle(":lib:cnavRenameMethod", "--pattern=lib.Greeter.greet", "--new-name=hello").build()
        assertTrue("Greeter().hello()" in File(project, "app/src/main/kotlin/app/Main.kt").readText())

        gradle("cnavRenameMethod", "--pattern=lib.Greeter.hello", "--new-name=salute").build()
        assertTrue("Greeter().salute()" in File(project, "app/src/main/kotlin/app/Main.kt").readText())
        gradle("compileKotlin").build()
    }

    @Test
    fun `version lists the tasks with their options`() {
        setUp()

        val run = gradle("cnavVersion", "--format=llm").build()

        assertTrue("code-navigator " in run.text() && "cnavImpact " in run.text() && "--changed-since" in run.text(), run.text())
    }

    @Test
    fun `effects runs with branches from source in the worker`() {
        setUp()

        val run = gradle("cnavEffects", "--pattern=AuditService.auditUser", "--format=llm").build()

        assertTrue("Effects of com.example.services.AuditService.auditUser" in run.text(), run.text())
    }

    @Test
    fun `decisions shows an entry point's branches from source in the worker`() {
        setUp()

        val run = gradle("cnavDecisions", "--pattern=UserRoute.handleReset", "--format=llm").build()

        assertTrue("com.example.routes.UserRoute.handleReset" in run.text() && "if (repository.findById(userId) == null)" in run.text(), run.text())
    }

    @Test
    fun `entry-points lists a method's choices from source in the worker`() {
        setUp()
        File(project, "cnav-config.json").writeText("""{"effects": {"Notification": ["*.UserService.sendResetNotification"]}}""")

        val run = gradle("cnavEntryPoints", "--pattern=UserRoute.handleReset", "--format=llm").build()

        assertTrue("com.example.routes.UserRoute.handleReset" in run.text() && "if (repository.findById(userId) == null)" in run.text(), run.text())
    }
}
