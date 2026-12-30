package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.*

import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import no.f12.codenavigator.navigation.dsm.CycleDetail
import no.f12.codenavigator.navigation.dsm.CycleEdge
import no.f12.codenavigator.navigation.dsm.CyclesFormatter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CyclesFormatterTest {

    private val moduleLabels = mapOf(
        PackageName("api") to setOf(":web"),
        PackageName("service") to setOf(":service"),
    )

    @Test
    fun `no cycles produces message`() {
        val output = CyclesFormatter.format(emptyList())

        assertEquals("No dependency cycles found.", output)
    }

    @Test
    fun `formats a single cycle with class-level edges`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details)

        assertTrue(output.contains("CYCLE: api, service"))
        assertTrue(output.contains("api -> service (1 ref):"))
        assertTrue(output.contains("api.Controller -> service.Service"))
        assertTrue(output.contains("service -> api (1 ref):"))
        assertTrue(output.contains("service.Service -> api.Controller"))
        assertTrue(output.contains("Weakest link"), "Should show weakest link suggestion, got:\n$output")
    }

    @Test
    fun `module-aware TEXT labels cycle packages and edges`() {
        val output = CyclesFormatter.format(singleCycle(), moduleLabels = moduleLabels)

        assertTrue(output.contains("CYCLE: [:web] api, [:service] service"), output)
        assertTrue(output.contains("[:web] api -> [:service] service"), output)
    }

    @Test
    fun `module-aware LLM labels cycle packages and edges`() {
        val output = CyclesFormatter.formatLlm(singleCycle(), moduleLabels = moduleLabels)

        assertTrue(output.contains("CYCLE [:web] api,[:service] service"), output)
        assertTrue(output.contains("[:web] api->[:service] service"), output)
    }

    @Test
    fun `module-aware JSON includes additive packageModules field`() {
        val output = CyclesFormatter.formatJson(singleCycle(), moduleLabels = moduleLabels)

        assertTrue(output.contains("\"packageModules\""), output)
        assertTrue(output.contains("\"modules\":[\":web\"]"), output)
        assertTrue(output.contains("\"modules\":[\":service\"]"), output)
    }

    private fun singleCycle(): List<CycleDetail> = listOf(
        CycleDetail(
            packages = listOf(PackageName("api"), PackageName("service")),
            edges = listOf(
                CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
            ),
        ),
    )

    @Test
    fun `formats multiple cycles separated by blank lines`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("a"), PackageName("b")),
                edges = listOf(
                    CycleEdge(PackageName("a"), PackageName("b"), setOf(ClassName("a.X") to ClassName("b.Y"))),
                    CycleEdge(PackageName("b"), PackageName("a"), setOf(ClassName("b.Y") to ClassName("a.X"))),
                ),
            ),
            CycleDetail(
                packages = listOf(PackageName("x"), PackageName("y"), PackageName("z")),
                edges = listOf(
                    CycleEdge(PackageName("x"), PackageName("y"), setOf(ClassName("x.A") to ClassName("y.B"))),
                    CycleEdge(PackageName("y"), PackageName("z"), setOf(ClassName("y.B") to ClassName("z.C"))),
                    CycleEdge(PackageName("z"), PackageName("x"), setOf(ClassName("z.C") to ClassName("x.A"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details)

        assertTrue(output.contains("CYCLE: a, b"))
        assertTrue(output.contains("CYCLE: x, y, z"))
        assertTrue(output.contains("\n\n"), "Cycles should be separated by blank line")
    }

    @Test
    fun `the prefix header says which packages are outside the prefix and shown in full`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("com.example.api"), PackageName("com")),
                edges = listOf(
                    CycleEdge(PackageName("com.example.api"), PackageName("com"), setOf(ClassName("com.example.api.A") to ClassName("com.B"))),
                    CycleEdge(PackageName("com"), PackageName("com.example.api"), setOf(ClassName("com.B") to ClassName("com.example.api.A"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, displayPrefix = PackageName("com.example"))

        assertTrue(output.lines().first().contains("packages outside it, such as com, are shown in full"), output)
    }

    @Test
    fun `an empty result still says how many composition roots were left out`() {
        assertEquals("No package cycles detected.", CyclesFormatter.emptyMessage(0))
        assertTrue(CyclesFormatter.emptyMessage(2).startsWith("No package cycles detected."))
        assertTrue(CyclesFormatter.emptyMessage(2).contains("2 composition-root classes left out"))
        assertTrue(CyclesFormatter.emptyMessage(1).contains("1 composition-root class left out"))
    }

    @Test
    fun `shows prefix header when displayPrefix is non-empty`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, displayPrefix = PackageName("com.example"))

        assertTrue(output.contains("Common prefix: com.example"), "Should show common prefix header, got:\n$output")
        assertTrue(output.contains("CYCLE:"), "Should still show cycle info")
    }

    @Test
    fun `omits prefix header when displayPrefix is empty`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, displayPrefix = PackageName(""))

        assertTrue(!output.contains("Common prefix:"), "Should not show prefix when empty")
    }

    @Test
    fun `strips class names when displayPrefix is set`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("com.example.api.Controller") to ClassName("com.example.service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("com.example.service.Service") to ClassName("com.example.api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, displayPrefix = PackageName("com.example"))

        assertTrue(output.contains("api.Controller -> service.Service"), "Should show stripped class names, got:\n$output")
        assertTrue(!output.contains("com.example.api.Controller"), "Should not show full class names, got:\n$output")
    }

    @Test
    fun `two-package cycle includes recommendation to extract shared types`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details)

        assertTrue(output.contains("Extract shared types"), "Should include recommendation, got:\n$output")
    }

    @Test
    fun `three-plus-package cycle includes recommendation`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("a"), PackageName("b"), PackageName("c")),
                edges = listOf(
                    CycleEdge(PackageName("a"), PackageName("b"), setOf(ClassName("a.X") to ClassName("b.Y"))),
                    CycleEdge(PackageName("b"), PackageName("c"), setOf(ClassName("b.Y") to ClassName("c.Z"))),
                    CycleEdge(PackageName("c"), PackageName("a"), setOf(ClassName("c.Z") to ClassName("a.X"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details)

        assertTrue(output.contains("Extract shared types"), "Should include recommendation, got:\n$output")
    }

    @Test
    fun `shows full class names when displayPrefix is empty`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("com.example.api.Controller") to ClassName("com.example.service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("com.example.service.Service") to ClassName("com.example.api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, displayPrefix = PackageName(""))

        assertTrue(output.contains("com.example.api.Controller -> com.example.service.Service"), "Should show full class names when no prefix, got:\n$output")
    }

    @Test
    fun `appends test-involvement notice when provided`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, testInvolvement = TestInvolvement.Counts(testInvolved = 1, total = 2))

        assertTrue(output.contains("test-involvement: 1 of 2 cycle edges involve test sources"), "Should render the notice, got:\n$output")
    }

    @Test
    fun `omits test-involvement notice when null`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.format(details, testInvolvement = null)

        assertTrue(!output.contains("test-involvement"), "Should not render a notice when testInvolvement is null")
    }

    // === formatJson (moved from JsonFormatter.formatCycles) ===

    @Test
    fun `formatJson returns empty cycles array for empty input`() {
        val output = CyclesFormatter.formatJson(emptyList())

        assertEquals("""{"cycles":[]}""", output)
    }

    @Test
    fun `formatJson includes packages and class edges`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                ),
            ),
        )

        val output = CyclesFormatter.formatJson(details)

        assertTrue(output.contains("\"packages\":[\"api\",\"service\"]"))
        assertTrue(output.contains("\"source\":\"api.Controller\""))
        assertTrue(output.contains("\"target\":\"service.Service\""))
    }

    // === formatLlm (moved from LlmFormatter.formatCycles) ===

    @Test
    fun `formatLlm returns no-cycles message for empty input`() {
        val output = CyclesFormatter.formatLlm(emptyList())

        assertEquals("(no cycles)", output)
    }

    @Test
    fun `formatLlm includes cycle and break suggestion with interpretation footer`() {
        val details = listOf(
            CycleDetail(
                packages = listOf(PackageName("api"), PackageName("service")),
                edges = listOf(
                    CycleEdge(PackageName("api"), PackageName("service"), setOf(ClassName("api.Controller") to ClassName("service.Service"))),
                    CycleEdge(PackageName("service"), PackageName("api"), setOf(ClassName("service.Service") to ClassName("api.Controller"))),
                ),
            ),
        )

        val output = CyclesFormatter.formatLlm(details)

        assertTrue(output.contains("CYCLE api,service"))
        assertTrue(output.contains("break:"))
        assertTrue(output.contains(CyclesFormatter.CYCLES_INTERPRETATION))
    }
}
