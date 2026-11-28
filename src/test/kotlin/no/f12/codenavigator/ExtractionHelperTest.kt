package no.f12.codenavigator

import no.f12.codenavigator.registry.BuildTool
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shell helper agent help documents must turn wrapped output into something jq can read. */
class ExtractionHelperTest {

    private fun sedOf(help: String): String =
        Regex("""cnav\(\) \{ .*? \| (sed .*'); \}""").find(help)!!.groupValues[1]

    @Test
    fun `the documented helper extracts exactly the json between the markers`() {
        val help = AgentHelpText.generate(BuildTool.GRADLE, section = "extraction")
        val wrapped = "> Task :cnavListClasses\n---CNAV_BEGIN---\n[{\"className\":\"a.B\"}]\n---CNAV_END---\nBUILD SUCCESSFUL\n"

        val process = ProcessBuilder("sh", "-c", sedOf(help)).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write(wrapped) }
        val out = process.inputStream.bufferedReader().readText()
        process.waitFor()

        assertEquals("[{\"className\":\"a.B\"}]\n", out)
    }
}
