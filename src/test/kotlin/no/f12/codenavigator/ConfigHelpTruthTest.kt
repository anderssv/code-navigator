package no.f12.codenavigator

import no.f12.codenavigator.registry.BuildTool
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** config-help must describe options as each task really has them. */
class ConfigHelpTruthTest {

    private val gradle = ConfigHelpText.generate(BuildTool.GRADLE)
    private val maven = ConfigHelpText.generate(BuildTool.MAVEN)

    private fun line(help: String, option: String, task: String) =
        help.lines().filter { it.trimStart().startsWith(option) && task in it }

    @Test
    fun `retired flags are not offered`() {
        for (help in listOf(gradle, maven)) {
            assertFalse("still honored" in help, "claims -Pllm/-Pprod-only work")
            assertFalse(help.lines().any { it.trimStart().startsWith("--llm") || it.trimStart().startsWith("-Dllm") }, "offers llm")
        }
    }

    @Test
    fun `options that share a name keep each task's own description and default`() {
        val usagesMethod = line(gradle, "--method", "cnavFindUsages")
        assertTrue(usagesMethod.isNotEmpty() && usagesMethod.none { "Deprecated" in it }, "$usagesMethod")

        val callersDepth = line(gradle, "--depth", "cnavFindCallers")
        assertTrue(callersDepth.isNotEmpty() && callersDepth.none { "default: 5" in it }, "$callersDepth")
    }
}
