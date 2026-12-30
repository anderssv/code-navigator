package no.f12.codenavigator.navigation.converge

import no.f12.codenavigator.config.ProjectConfig
import no.f12.codenavigator.analysis.FileChange
import no.f12.codenavigator.analysis.GitCommit
import no.f12.codenavigator.navigation.Call
import no.f12.codenavigator.navigation.TestClassWriter
import no.f12.codenavigator.navigation.types.SourceSet
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** Risk needs structure: a class that calls nothing and nothing calls has no structural risk, however often it changes. */
class ConvergeRiskTest {

    @TempDir lateinit var dir: File

    @Test
    fun `classes without calls in or out are not ranked`() {
        val classes = File(dir, "classes").apply { mkdirs() }
        TestClassWriter.writeClassWithCalls(classes, "com/x/A", "A.kt", "run", listOf(Call("com/x/B", "run", "()V")))
        TestClassWriter.writeClassWithCalls(classes, "com/x/B", "B.kt", "run", emptyList())
        TestClassWriter.writeClassWithCalls(classes, "com/x/Lonely", "Lonely.kt", "run", emptyList())
        val files = listOf("A", "B", "Lonely").map { FileChange(1, 0, "src/main/kotlin/com/x/$it.kt") }
        files.forEach { File(dir, it.path).apply { parentFile.mkdirs() }.writeText("package com.x\n") }
        val commits = (1..5).map { GitCommit("h$it", LocalDate.of(2026, 1, it), "T", files) }

        val output = ConvergeOrchestrator.run(ConvergeConfig.parse(mapOf("mode" to "risk")), listOf(classes to SourceSet.MAIN), commits, dir, ProjectConfig.load(dir), File(dir, "graph.cache"), File(dir, "skipped.txt"))

        assertEquals(listOf("com.x.A", "com.x.B"), (output as ConvergeOutput.Risk).output.entries.map { it.className.value }.sorted())
    }
}
