package no.f12.codenavigator

import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * doc/tasks.md is generated from TaskRegistry and TaskDocs, the same source as `cnavHelp`, so it can't drift again (the
 * hand-written one used `-P` options that now fail and described a removed task). Regenerate with
 * `CNAV_UPDATE_DOCS=1 ./gradlew test --tests '*TasksDocTest'`.
 */
class TasksDocTest {

    private val file = File("doc/tasks.md")

    private fun generated(): String = buildString {
        appendLine("# Task Reference")
        appendLine()
        appendLine("Generated from the task registry, the same source as `cnavHelp` / `mvn cnav:help`. Do not edit by hand:")
        appendLine("regenerate with `CNAV_UPDATE_DOCS=1 ./gradlew test --tests '*TasksDocTest'`.")
        appendLine()
        appendLine("Maven takes the same options as `-D<name>=<value>` on `mvn cnav:<goal>` (e.g. `mvn cnav:find-callers -Dpattern=Foo.bar`).")
        appendLine()
        appendLine("## All tasks (Gradle)")
        appendLine()
        appendLine("```")
        appendLine(HelpText.generate(BuildTool.GRADLE).trimEnd())
        appendLine("```")
        for (task in TaskRegistry.ALL_TASKS.sortedBy { it.goal }) {
            appendLine()
            appendLine("## ${task.goal}")
            appendLine()
            appendLine("```")
            appendLine(HelpText.generate(BuildTool.GRADLE, task.goal).trimEnd())
            appendLine("```")
        }
    }.replace("\r\n", "\n")

    @Test
    fun `doc tasks md matches the generated help`() {
        val expected = generated()
        if (System.getenv("CNAV_UPDATE_DOCS") == "1") file.writeText(expected)
        assertEquals(expected, file.readText(), "doc/tasks.md is out of date: run CNAV_UPDATE_DOCS=1 ./gradlew test --tests '*TasksDocTest'")
    }
}
