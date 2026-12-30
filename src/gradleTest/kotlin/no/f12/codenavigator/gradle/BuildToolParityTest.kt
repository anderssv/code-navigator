package no.f12.codenavigator.gradle

import no.f12.codenavigator.registry.TaskKind
import no.f12.codenavigator.registry.TaskRegistry
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every query task, run by Gradle and by Maven on the same sources (test-project-maven, with the same git history)
 * with the same options, must give the same JSON. Differences are drift between the two adapters. Run with
 * `./gradlew parityTest` (installs the Maven plugin first).
 */
@Tag("parity")
class BuildToolParityTest {

    @TempDir lateinit var work: File

    private val repoRoot = File(System.getProperty("cnav.repoRoot") ?: ".")
    private val version = System.getProperty("cnav.version") ?: error("cnav.version not set: run ./gradlew parityTest")

    /** Tasks whose output is about the build tool or plugin itself (version: a jar under Maven, classes under TestKit). */
    private val notComparable = setOf("help", "agent-help", "config-help", "setup", "version")

    private fun copyFixture(dir: File): File {
        val source = File(repoRoot, "test-project-maven")
        source.walkTopDown().filter { it.isFile && !it.relativeTo(source).path.startsWith("target") }
            .forEach { it.copyTo(File(dir, it.relativeTo(source).path)) }
        val env = mapOf("GIT_AUTHOR_DATE" to "2026-01-01T12:00:00", "GIT_COMMITTER_DATE" to "2026-01-01T12:00:00")
        for (args in listOf(listOf("init", "-q"), listOf("add", "."), listOf("-c", "user.name=T", "-c", "user.email=t@t", "-c", "commit.gpgSign=false", "commit", "-qm", "fixture"))) {
            run(dir, listOf("git") + args, env)
        }
        return dir
    }

    private fun run(dir: File, command: List<String>, env: Map<String, String> = emptyMap()): String {
        val pb = ProcessBuilder(command).directory(dir).redirectErrorStream(true)
        pb.environment().putAll(env)
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
        val p = pb.start()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor(10, TimeUnit.MINUTES)) { "timed out: $command" }
        return out
    }

    private val goals = TaskRegistry.ALL_TASKS.filter { it.kind == TaskKind.QUERY && it.goal !in notComparable }
        .sortedBy { it.goal }

    private fun options(goal: String): List<Pair<String, String?>> {
        val task = TaskRegistry.ALL_TASKS.first { it.goal == goal }
        // Example values are written for a shell: "a\\.b" in double quotes is a\.b.
        fun unshell(v: String) = if (v.length >= 2 && v.startsWith('"') && v.endsWith('"')) v.drop(1).dropLast(1).replace("\\\\", "\\") else v
        val example = task.examples.firstOrNull()?.params.orEmpty().map { (p, v) -> p.name to v?.let(::unshell) }
        return example.filterNot { it.first == "format" } + ("format" to "json")
    }

    private fun blocks(output: String): List<String> =
        Regex("---CNAV_BEGIN---\\n(.*?)\\n---CNAV_END---", RegexOption.DOT_MATCHES_ALL).findAll(output).map { it.groupValues[1] }.toList()

    /** Paths, and the one intended difference: how each tool spells a task and an option in hints. */
    private fun normalize(text: String, projectDir: File, gradle: Boolean): String {
        var t = text.replace(projectDir.canonicalPath, "<P>").replace(projectDir.absolutePath, "<P>")
        if (gradle) {
            for (task in TaskRegistry.ALL_TASKS) t = t.replace(no.f12.codenavigator.registry.TaskDef.goalToGradleTaskName(task.goal), "cnav:${task.goal}")
            t = t.replace(Regex("(?<![\\w-])--([a-z][a-z-]*)"), "-D$1").replace("./gradlew", "mvn")
        }
        return t
    }

    @Test
    fun `query tasks give the same json in gradle and maven`() {
        val gradleDir = copyFixture(File(work, "g"))
        File(gradleDir, "settings.gradle.kts").writeText("rootProject.name = \"maven-test-project\"\n")
        File(gradleDir, "build.gradle.kts").writeText(
            """
            plugins {
                kotlin("jvm") version "2.2.0"
                id("no.f12.code-navigator")
            }
            kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
            java { targetCompatibility = JavaVersion.VERSION_17 }
            repositories { mavenCentral() }
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
                testImplementation(kotlin("test"))
            }
            """.trimIndent(),
        )
        // The Gradle build files exist only in this copy: not a change to the project.
        File(gradleDir, ".git/info/exclude").appendText("\n/build.gradle.kts\n/settings.gradle.kts\n")
        // Every goal is its own mvn process, so they run side by side, each worker in its own copy of the fixture
        // (a goal writes its caches under the project).
        val workers = 4
        val mavenDirs = (0 until workers).map { copyFixture(File(work, "m$it")) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(workers + 1)
        try {
            pool.invokeAll(mavenDirs.map { dir -> java.util.concurrent.Callable { run(dir, listOf(File(repoRoot, "mvnw").path, "-q", "test-compile")) } }).forEach { it.get() }

            val timings = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val gradleRun = pool.submit<Map<String, String?>> {
                goals.associate { goal ->
                    val started = System.nanoTime()
                    val args = listOf(no.f12.codenavigator.registry.TaskDef.goalToGradleTaskName(goal.goal)) +
                        options(goal.goal).map { (k, v) -> if (v == null) "--$k" else "--$k=$v" }
                    val result = GradleRunner.create().withProjectDir(gradleDir).withPluginClasspath().withArguments(args + "-q").run()
                    timings.add("gradle ${goal.goal} ${(System.nanoTime() - started) / 1_000_000} ms")
                    goal.goal to (blocks(result.output).singleOrNull()?.let { normalize(it, gradleDir, gradle = true) } ?: "NO OUTPUT:\n${result.output.takeLast(600)}")
                }
            }
            val free = java.util.concurrent.LinkedBlockingQueue(mavenDirs)
            val mavenRuns = goals.map { goal ->
                pool.submit<Pair<String, String>> {
                    val dir = free.take()
                    try {
                        val args = listOf(File(repoRoot, "mvnw").path, "-q", "-o", "no.f12:code-navigator-maven-plugin:$version:${goal.goal}") +
                            options(goal.goal).map { (k, v) -> "-D$k" + (v?.let { "=$it" } ?: "") }
                        val started = System.nanoTime()
                        val out = run(dir, args, mapOf("MAVEN_OPTS" to "-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xshare:auto"))
                        timings.add("maven ${goal.goal} ${(System.nanoTime() - started) / 1_000_000} ms")
                        goal.goal to (blocks(out).singleOrNull()?.let { normalize(it, dir, gradle = false) } ?: "NO OUTPUT:\n${out.takeLast(600)}")
                    } finally {
                        free.put(dir)
                    }
                }
            }
            val gradle = gradleRun.get()
            val maven = mavenRuns.associate { it.get() }
            writeResults(gradle, maven, timings.sorted().joinToString("\n", postfix = "\n"))
        } finally {
            pool.shutdownNow()
        }
    }

    private fun writeResults(gradle: Map<String, String?>, maven: Map<String, String>, timings: String) {
        val differing = goals.map { it.goal }.filter { gradle[it] != maven[it] }
        File(repoRoot, "build/parity").apply { deleteRecursively(); mkdirs() }.let { dir ->
            for (g in differing) {
                File(dir, "$g.gradle.json").writeText(gradle[g] ?: "")
                File(dir, "$g.maven.json").writeText(maven[g] ?: "")
            }
        }
        File(repoRoot, "build/parity/timings.txt").writeText(timings)
        assertEquals(emptyList(), differing, "outputs differ (see build/parity/): $differing")
    }
}
