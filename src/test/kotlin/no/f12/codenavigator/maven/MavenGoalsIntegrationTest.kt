package no.f12.codenavigator.maven

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Runs the real Maven goals the way a user does: as separate `mvn <goal>` invocations against a Kotlin Maven
 * project (test-project-maven) that does not declare the plugin. Run with `./gradlew mavenTest`, which first
 * installs this build of the plugin into the local Maven repository.
 *
 * The goals' unit tests can't catch what these do: how a mojo turns a MavenProject into source roots, and
 * whether the plugin's own classpath is complete. Both were broken (every refactoring goal reported "No changes
 * needed" in Kotlin projects) with a fully green unit suite.
 */
@Tag("maven")
class MavenGoalsIntegrationTest {

    @TempDir
    lateinit var workDir: File

    private val repoRoot = File(System.getProperty("cnav.repoRoot") ?: error("cnav.repoRoot not set: run ./gradlew mavenTest"))
    private val version = System.getProperty("cnav.version") ?: error("cnav.version not set: run ./gradlew mavenTest")

    private data class Run(val exitCode: Int, val output: String)

    private fun freshProject(): File {
        val copy = File(workDir, "project-${System.nanoTime()}")
        val source = File(repoRoot, "test-project-maven")
        source.walkTopDown()
            .filter { it.isFile && !it.relativeTo(source).path.startsWith("target") }
            .forEach { file -> file.copyTo(File(copy, file.relativeTo(source).path)) }
        return copy
    }

    private fun mvn(pom: File, vararg args: String): Run {
        val process = ProcessBuilder(listOf(File(repoRoot, "mvnw").path, "-q", "-f", pom.path) + args)
            .directory(repoRoot)
            .redirectErrorStream(true)
            .also { it.environment()["JAVA_HOME"] = System.getProperty("java.home") }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(10, TimeUnit.MINUTES)) { "mvn timed out: ${args.toList()}" }
        return Run(process.exitValue(), output)
    }

    private fun goal(name: String) = "no.f12:code-navigator-maven-plugin:$version:$name"

    private fun compile(pom: File) {
        val run = mvn(pom, "compile")
        assertEquals(0, run.exitCode, "fixture failed to compile:\n${run.output}")
    }

    private val moveAuditService = arrayOf(
        "-Dfrom=com.example.services.AuditService",
        "-Dto=com.example.domain.AuditService",
    )

    @Test
    fun `move-class previews the move in a Kotlin project whose sources are only declared on kotlin-maven-plugin`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(File(project, "pom.xml"), goal("move-class"), *moveAuditService, "-Dpreview")

        assertEquals(0, run.exitCode, run.output)
        assertFalse(run.output.contains("No changes needed"), "reported success for a scan that found nothing:\n${run.output}")
        assertTrue(run.output.contains("Preview: move com.example.services.AuditService"), run.output)
        assertTrue(run.output.contains("+ package com.example.domain"), run.output)
        assertTrue(File(project, "src/main/kotlin/com/example/services/AuditService.kt").exists(), "preview must not touch the disk")
    }

    @Test
    fun `move-class applies the move, rewrites the caller's import, and the project still compiles`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("move-class"), *moveAuditService)

        assertEquals(0, run.exitCode, run.output)
        assertTrue(run.output.contains("Applied: move"), run.output)
        assertFalse(File(project, "src/main/kotlin/com/example/services/AuditService.kt").exists())
        assertTrue(File(project, "src/main/kotlin/com/example/domain/AuditService.kt").readText().contains("package com.example.domain"))
        val caller = File(project, "src/main/kotlin/com/example/routes/UserRoute.kt").readText()
        assertTrue(caller.contains("import com.example.domain.AuditService"), caller)
        assertFalse(caller.contains("import com.example.services.AuditService"), caller)

        compile(pom)
    }

    @Test
    fun `move-class works when sourceDirs is configured on the plugin rather than on an execution`() {
        val project = freshProject()
        val pom = File(project, "pom-plugin-level.xml")
        compile(pom)

        val run = mvn(pom, goal("move-class"), *moveAuditService, "-Dpreview")

        assertTrue(run.output.contains("Preview: move com.example.services.AuditService"), run.output)
    }

    @Test
    fun `move-file works against the same project`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(
            File(project, "pom.xml"), goal("move-file"),
            "-Dfrom-file=src/main/kotlin/com/example/services/AuditService.kt", "-Dto-package=com.example.domain", "-Dpreview",
        )

        assertTrue(run.output.contains("Preview: move-file"), run.output)
        assertFalse(run.output.contains("No changes needed"), run.output)
    }

    @Test
    fun `a class that does not exist is reported as not found with the number of files scanned`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(File(project, "pom.xml"), goal("move-class"), "-Dfrom=com.example.services.Nope", "-Dto=com.example.domain.Nope", "-Dpreview")

        assertFalse(run.output.contains("No changes needed"), run.output)
        assertTrue(run.output.contains("com.example.services.Nope was not found in the"), run.output)
        assertTrue(Regex("""\d+ Kotlin source file""").containsMatchIn(run.output), run.output)
    }

    @Test
    fun `size sees the Kotlin sources too`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(File(project, "pom.xml"), goal("size"), "-Dover=1")

        assertTrue(run.output.contains("UserService.kt"), run.output)
    }

    @Test
    fun `call-paths finds the path from a route to a service method`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(
            File(project, "pom.xml"), goal("call-paths"),
            "-Dfrom=UserRoute.handleDeactivate", "-Dto=UserService.deactivateUser", "-Dformat=llm",
        )

        assertEquals(0, run.exitCode, run.output)
        // Arrows can print as '?' when mvn runs without a UTF-8 locale, so check names only.
        assertTrue(run.output.contains("entries=1 "), run.output)
        assertTrue(Regex("""com\.example\.routes\.UserRoute\.handleDeactivate \S+ . com\.example\.services\.UserService\.deactivateUser""").containsMatchIn(run.output), run.output)
    }

    @Test
    fun `find-callees with branches shows the early returns read from the Kotlin source`() {
        val project = freshProject()
        compile(File(project, "pom.xml"))

        val run = mvn(File(project, "pom.xml"), goal("find-callees"), "-Dpattern=UserService.resetPassword", "-Dmaxdepth=1", "-Dbranches=true", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue(run.output.contains("if (repository.findById(userId) == null) L"), run.output)
        assertTrue(run.output.contains("return UserError.NotFound(userId) L"), run.output)
    }

    @Test
    fun `move-class with move-tests moves the mirroring test too, and without it says the test stays`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val hint = mvn(pom, goal("move-class"), *moveAuditService, "-Dpreview")
        assertTrue(hint.output.contains("AuditServiceTest.kt stays in the old package") && hint.output.contains("-Dmove-tests=true"), hint.output)

        val run = mvn(pom, goal("move-class"), *moveAuditService, "-Dmove-tests")

        assertEquals(0, run.exitCode, run.output)
        assertFalse(File(project, "src/test/kotlin/com/example/services/AuditServiceTest.kt").exists(), run.output)
        assertTrue(File(project, "src/test/kotlin/com/example/domain/AuditServiceTest.kt").readText().contains("package com.example.domain"))
    }

    @Test
    fun `find-usages from a file and line, with a summary line first`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("find-usages"), "-Dfile=src/main/kotlin/com/example/services/AuditService.kt", "-Dline=9", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue(Regex("""\d+ references? in 2 files \(prod 1, test 1\)""").containsMatchIn(run.output), run.output)
        assertTrue(run.output.contains("UserRoute") && run.output.contains("AuditServiceTest"), run.output)
    }

    @Test
    fun `an option of another goal is reported instead of silently ignored, and pattern works on rename-method`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("rename-method"), "-Dpattern=AuditService.auditUser", "-Dnew-name=audit", "-Dpreview", "-Dmaxdepth=2")

        assertEquals(0, run.exitCode, run.output)
        assertTrue(run.output.contains("Ignored -Dmaxdepth") && run.output.contains("-Dpattern"), run.output)
        assertTrue(run.output.contains("rename com.example.services.AuditService.auditUser -> audit"), run.output)
    }

    @Test
    fun `impact of a method lists the route that reaches it and the test to run`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("impact"), "-Dpattern=AuditService.auditUser", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue(run.output.contains("Change impact of com.example.services.AuditService.auditUser:"), run.output)
        assertTrue(run.output.contains("UserRoute") && run.output.contains("com.example.services.AuditServiceTest"), run.output)
    }

    @Test
    fun `safe-delete compiles first, so it never decides from missing classes that a used method is unused`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        val service = File(project, "src/main/kotlin/com/example/services/AuditService.kt")

        val run = mvn(pom, goal("safe-delete"), "-Dpattern=com.example.services.AuditService.auditUser")

        assertTrue(service.readText().contains("fun auditUser"), "deleted a method UserRoute calls:\n${run.output}")
        assertTrue(File(project, "target/classes").exists(), "did not compile first:\n${run.output}")
    }

    @Test
    fun `failures exit non-zero - a bad parameter, a refused safe-delete, a move onto an existing file`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val badParam = mvn(pom, goal("move-class"), "-Dfrom=com.example.services.AuditService")
        val refused = mvn(pom, goal("safe-delete"), "-Dpattern=com.example.services.AuditService.auditUser")
        val collision = mvn(
            pom, goal("move-file"),
            "-Dfrom-file=src/main/kotlin/com/example/services/AuditService.kt", "-Dto-package=com.example.domain",
            "-Dpreview",
        ).also { File(project, "src/main/kotlin/com/example/domain/AuditService.kt").writeText("package com.example.domain\n") }
        val collisionRun = mvn(
            pom, goal("move-file"),
            "-Dfrom-file=src/main/kotlin/com/example/services/AuditService.kt", "-Dto-package=com.example.domain",
        )

        assertTrue(badParam.exitCode != 0, "bad parameter succeeded:\n${badParam.output}")
        assertTrue(refused.exitCode != 0 && refused.output.contains("Cannot delete"), "refusal succeeded:\n${refused.output}")
        assertEquals(0, collision.exitCode, collision.output)
        assertTrue(collisionRun.exitCode != 0, "move onto an existing file succeeded:\n${collisionRun.output}")
        assertFalse(collisionRun.output.contains("No changes needed"), collisionRun.output)
    }

    @Test
    fun `execute-plan writes all steps or none`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)
        val plan = File(project, "plan.json")
        val audit = File(project, "src/main/kotlin/com/example/services/AuditService.kt")

        plan.writeText("""[{"action":"move","type":"com.example.services.AuditService","to":"com.example.audit"},{"action":"move","type":"com.example.Missing","to":"com.example.audit"}]""")
        val failing = mvn(pom, goal("execute-plan"), "-Dplan-file=${plan.path}")

        assertTrue(failing.exitCode != 0, "a failed step succeeded:\n${failing.output}")
        assertTrue(audit.exists(), "the good step was written although another failed:\n${failing.output}")

        plan.writeText("""[{"action":"move","type":"com.example.services.AuditService","to":"com.example.audit"}]""")
        // Relative to the project, not to where mvn runs (the repo root here).
        val ok = mvn(pom, goal("execute-plan"), "-Dplan-file=plan.json")

        assertEquals(0, ok.exitCode, ok.output)
        assertTrue(!audit.exists() && File(project, "src/main/kotlin/com/example/audit/AuditService.kt").exists(), ok.output)
    }

    @Test
    fun `change-signature rewrites the declaration and its callers and the project still compiles`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("change-signature"), "-Dtarget-class=com.example.services.AuditService", "-Dmethod=auditUser",
            "-Dparams=userId: String, reason: String", "-Ddefaults=reason=\"manual\"")

        assertEquals(0, run.exitCode, run.output)
        assertTrue("reason: String" in File(project, "src/main/kotlin/com/example/services/AuditService.kt").readText(), run.output)
        compile(pom)
    }

    @Test
    fun `version reports the installed version and the tasks`() {
        val pom = File(freshProject(), "pom.xml")

        val run = mvn(pom, goal("version"), "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue("code-navigator $version" in run.output && "cnav:impact " in run.output, run.output)
    }

    @Test
    fun `effects lists a method's effects or says none were found`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("effects"), "-Dpattern=AuditService.auditUser", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue("Effects of com.example.services.AuditService.auditUser" in run.output, run.output)
    }

    @Test
    fun `decisions shows an entry point's branches from source`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)

        val run = mvn(pom, goal("decisions"), "-Dpattern=UserRoute.handleReset", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue("com.example.routes.UserRoute.handleReset" in run.output && "if (repository.findById(userId) == null)" in run.output, run.output)
    }

    @Test
    fun `entry-points lists a method's choices from source`() {
        val project = freshProject()
        val pom = File(project, "pom.xml")
        compile(pom)
        File(project, "cnav-config.json").writeText("""{"effects": {"Notification": ["*.UserService.sendResetNotification"]}}""")

        val run = mvn(pom, goal("entry-points"), "-Dpattern=UserRoute.handleReset", "-Dformat=llm")

        assertEquals(0, run.exitCode, run.output)
        assertTrue("com.example.routes.UserRoute.handleReset" in run.output && "if (repository.findById(userId) == null)" in run.output, run.output)
    }
}
