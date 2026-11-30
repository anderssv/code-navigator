package no.f12.codenavigator.registry

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Core output is shared by Gradle and Maven, so it names tasks and options through templates (`{t:goal}`,
 * `{p:name=value}`) rendered for the tool in use, never in Gradle's spelling. Help texts built per tool are exempt.
 */
class ToolNeutralOutputTest {

    // Help texts are built per tool; the git runners pass git's own command-line options.
    private val exempt = setOf("TaskRegistry.kt", "TaskDocs.kt", "TaskDoc.kt", "BuildTool.kt", "AgentHelpText.kt", "HelpText.kt", "ConfigHelpText.kt",
        "Git.kt", "GitLogRunner.kt", "GitChangedLines.kt", "GitDiffRunner.kt")
    private fun isComment(line: String) = line.trimStart().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/**") }
    private val gradleSpelling = Regex(""""[^"\n]*(\bcnav[A-Z][A-Za-z]+|(?<![\w-])--[a-z][a-z-]+(?:=|\s+to\b))[^"\n]*"""")

    @Test
    fun `core output doesn't spell tasks or options the gradle way`() {
        val offenders = File("src/core/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in exempt }
            .flatMap { file -> file.readLines().mapIndexedNotNull { i, line -> if (!isComment(line) && gradleSpelling.containsMatchIn(line)) "${file.name}:${i + 1}: ${line.trim().take(110)}" else null } }
            .toList()

        assertEquals(emptyList(), offenders, offenders.joinToString("\n"))
    }
}
