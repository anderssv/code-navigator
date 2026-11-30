package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.config.OutputFormat
import no.f12.codenavigator.navigation.types.ClassName
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class HexRingFormatterTest {

    private val poll = ClassName("com.app.domain.Poll")
    private val port = ClassName("com.app.polls.PollsRepository")
    private val impl = ClassName("com.app.infra.SqlPollsRepository")
    private val root = ClassName("com.app.ApplicationKt")

    private fun output(
        layering: RingLayering,
        graph: RingGraph = RingGraph(classes = setOf(poll, port, impl)),
        unhonoured: List<UnhonouredDirective> = emptyList(),
        expectedRingCount: Int? = null,
        serviceTier: Set<ClassName> = emptySet(),
        domainServiceViolations: List<DomainServiceViolation> = emptyList(),
        portBypassViolations: List<PortBypassViolation> = emptyList(),
    ) = HexRingsOutput(
        layering = layering,
        graph = graph,
        unhonoured = unhonoured,
        expectedRingCount = expectedRingCount,
        testInvolvement = null,
        skippedFileWarning = null,
        serviceTier = serviceTier,
        domainServiceViolations = domainServiceViolations,
        portBypassViolations = portBypassViolations,
    )

    @Test
    fun `explains that no inversion boundary was found instead of reporting a ring ladder`() {
        val layering = RingLayering(
            ringCount = 1,
            diagnosis = RingDiagnosis.NO_INVERSION_BOUNDARY,
            rings = mapOf(poll to 0, port to 0, impl to 0),
        )

        val text = HexRingFormatter.format(output(layering), OutputFormat.TEXT)

        assertContains(text, "No dependency inversion")
        assertContains(text, "extract a port")
    }

    @Test
    fun `reports outward violations with the rings they cross`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, port to 0, impl to 1),
            violations = listOf(ClassRingViolation(poll, impl, 0, 1, RingViolationType.OUTWARD)),
        )

        val text = HexRingFormatter.format(output(layering), OutputFormat.TEXT)

        assertContains(text, "com.app.domain.Poll")
        assertContains(text, "com.app.infra.SqlPollsRepository")
        assertContains(text, "ring 0")
        assertContains(text, "ring 1")
    }

    @Test
    fun `names composition roots as excluded rather than placing them in a ring`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, port to 0, impl to 1),
        )
        val graph = RingGraph(classes = setOf(poll, port, impl, root), compositionRoots = setOf(root))

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertContains(text, "Composition root")
        assertContains(text, "com.app.ApplicationKt")
    }

    @Test
    fun `explains why a class was classified as a composition root`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, port to 0, impl to 1),
        )
        val graph = RingGraph(
            classes = setOf(poll, port, impl, root),
            ioClasses = setOf(impl),
            compositionRoots = setOf(root),
            compositionRootEvidence = mapOf(root to impl),
        )

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertContains(text, "com.app.ApplicationKt (wires: com.app.infra.SqlPollsRepository)")
    }

    @Test
    fun `labels a config-forced composition root distinctly from a structurally detected one`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, port to 0, impl to 1),
        )
        // root has no compositionRootEvidence entry -- it came from cnav-config.json's
        // rings.compositionRoots, not structural detection.
        val graph = RingGraph(
            classes = setOf(poll, port, impl, root),
            ioClasses = setOf(impl),
            compositionRoots = setOf(root),
        )

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertContains(text, "com.app.ApplicationKt (configured via cnav-config.json's rings.compositionRoots)")
    }

    @Test
    fun `warns about a directive that could not be honoured`() {
        val layering = RingLayering(1, RingDiagnosis.NO_INVERSION_BOUNDARY, mapOf(poll to 0))
        val unhonoured = listOf(UnhonouredDirective(DirectiveKind.ADAPTER, "com.app.gone.*"))

        val text = HexRingFormatter.format(output(layering, unhonoured = unhonoured), OutputFormat.TEXT)

        assertContains(text, "com.app.gone.*")
        assertContains(text, "matched no class")
    }

    @Test
    fun `reports a detected ring count that disagrees with the configured pin`() {
        val layering = RingLayering(3, RingDiagnosis.LAYERED, mapOf(poll to 0))

        val text = HexRingFormatter.format(output(layering, expectedRingCount = 2), OutputFormat.TEXT)

        assertContains(text, "expected 2")
    }

    @Test
    fun `does not report a pin that matches`() {
        val layering = RingLayering(2, RingDiagnosis.LAYERED, mapOf(poll to 0))

        val text = HexRingFormatter.format(output(layering, expectedRingCount = 2), OutputFormat.TEXT)

        assertFalse(text.contains("expected 2"))
    }

    @Test
    fun `marks a service-tier class in the ring listing`() {
        val service = ClassName("com.app.polls.PollService")
        val layering = RingLayering(2, RingDiagnosis.LAYERED, mapOf(poll to 0, service to 0, impl to 1))
        val graph = RingGraph(classes = setOf(poll, service, impl))

        val text = HexRingFormatter.format(output(layering, graph = graph, serviceTier = setOf(service)), OutputFormat.TEXT)

        assertContains(text, "com.app.polls.PollService")
        assertContains(text, "service tier")
    }

    @Test
    fun `reports a domain class depending on a service-tier class as a violation`() {
        val service = ClassName("com.app.polls.PollService")
        val layering = RingLayering(2, RingDiagnosis.LAYERED, mapOf(poll to 0, service to 0, impl to 1))

        val text = HexRingFormatter.format(
            output(layering, domainServiceViolations = listOf(DomainServiceViolation(poll, service))),
            OutputFormat.TEXT,
        )

        assertContains(text, "com.app.domain.Poll")
        assertContains(text, "com.app.polls.PollService")
        assertContains(text, "Domain")
    }

    @Test
    fun `reports a port bypass violation with the port that was skipped`() {
        val service = ClassName("com.app.polls.PollService")
        val layering = RingLayering(2, RingDiagnosis.LAYERED, mapOf(poll to 0, service to 0, impl to 1))

        val text = HexRingFormatter.format(
            output(layering, portBypassViolations = listOf(PortBypassViolation(service, impl, port))),
            OutputFormat.TEXT,
        )

        assertContains(text, "com.app.polls.PollService")
        assertContains(text, "com.app.infra.SqlPollsRepository")
        assertContains(text, "com.app.polls.PollsRepository")
        assertContains(text, "bypass")
    }

    @Test
    fun `flags evidence that is itself a project class as a likely structural bug, not a config decision`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, impl to 1),
            violations = listOf(ClassRingViolation(poll, impl, 0, 1, RingViolationType.OUTWARD)),
        )
        // impl's "evidence" is poll -- a project class, not a real external library reference.
        val graph = RingGraph(
            classes = setOf(poll, impl),
            ioClasses = setOf(impl),
            adapterReasons = mapOf(impl to AdapterReason.FRAMEWORK_TYPE),
            adapterEvidence = mapOf(impl to poll),
        )

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertContains(text, "project class")
        assertContains(text, "structural")
    }

    @Test
    fun `does not flag evidence that is a real external type as a structural bug`() {
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, impl to 1),
            violations = listOf(ClassRingViolation(poll, impl, 0, 1, RingViolationType.OUTWARD)),
        )
        val graph = RingGraph(
            classes = setOf(poll, impl),
            ioClasses = setOf(impl),
            adapterReasons = mapOf(impl to AdapterReason.FRAMEWORK_TYPE),
            adapterEvidence = mapOf(impl to ClassName("org.jetbrains.exposed.sql.Table")),
        )

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertFalse(text.contains("structural"))
    }

    // Field report (project-a, v0.1.116): 35 of 43 adapters shared one reason and 13 of those one
    // parameter type — invisible in the flat listing without a shell pipeline.
    @Test
    fun `summarises why classes were classified as adapters, with the dominant evidence types`() {
        val routesA = ClassName("com.app.web.AdminRoutes")
        val routesB = ClassName("com.app.web.ParticipantRoutes")
        val routingContext = ClassName("io.ktor.server.routing.RoutingContext")
        val layering = RingLayering(
            ringCount = 2,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0, routesA to 1, routesB to 1, impl to 1),
        )
        val graph = RingGraph(
            classes = setOf(poll, routesA, routesB, impl),
            ioClasses = setOf(routesA, routesB, impl),
            adapterReasons = mapOf(
                routesA to AdapterReason.FRAMEWORK_SIGNATURE,
                routesB to AdapterReason.FRAMEWORK_SIGNATURE,
                impl to AdapterReason.SINK_WITH_EXTERNAL_CALLS,
            ),
            adapterEvidence = mapOf(routesA to routingContext, routesB to routingContext),
        )

        val text = HexRingFormatter.format(output(layering, graph = graph), OutputFormat.TEXT)

        assertContains(text, "Why these are adapters (3 classes):")
        assertContains(text, "2  names a framework type in its signature")
        assertContains(text, "2  io.ktor.server.routing.RoutingContext")
        assertContains(text, "1  calls a library, calls nothing in the project")
    }

    @Test
    fun `omits the adapter summary when nothing was classified as an adapter`() {
        val layering = RingLayering(
            ringCount = 1,
            diagnosis = RingDiagnosis.LAYERED,
            rings = mapOf(poll to 0),
        )

        val text = HexRingFormatter.format(output(layering), OutputFormat.TEXT)

        assertFalse(text.contains("Why these are adapters"))
    }
}
