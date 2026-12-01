package no.f12.codenavigator

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.formatting.parseJsonObject
import no.f12.codenavigator.registry.BuildTool
import no.f12.codenavigator.registry.TaskRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** cnavVersion: what an agent needs to know which tasks and options this installed version has. */
class VersionTextTest {

    @Test
    fun `llm output is the version and one line per task with its options`() {
        val text = VersionText.generate(BuildTool.GRADLE, OutputFormat.LLM, version = "9.9.9")
        val lines = text.lines()

        assertEquals("code-navigator 9.9.9", lines.first())
        assertEquals(TaskRegistry.ALL_TASKS.size, lines.count { it.startsWith("cnav") })
        assertTrue(lines.any { it.startsWith("cnavImpact ") && "--changed-since" in it && "--scope" in it }, text)
    }

    @Test
    fun `json lists every task with its options, types and defaults`() {
        val json = parseJsonObject(VersionText.generate(BuildTool.MAVEN, OutputFormat.JSON, version = "9.9.9"))

        assertEquals("9.9.9", json["version"])
        @Suppress("UNCHECKED_CAST")
        val tasks = json["tasks"] as List<Map<String, Any?>>
        assertEquals(TaskRegistry.ALL_TASKS.map { it.goal }.toSet(), tasks.map { it["goal"] }.toSet())
        val impact = tasks.single { it["goal"] == "impact" }
        assertEquals("cnav:impact", impact["task"])
        @Suppress("UNCHECKED_CAST")
        val depth = (impact["options"] as List<Map<String, Any?>>).single { it["name"] == "depth" }
        assertEquals("5", depth["default"])
    }
}
