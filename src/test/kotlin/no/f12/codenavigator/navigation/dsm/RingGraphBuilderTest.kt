package no.f12.codenavigator.navigation.dsm

import no.f12.codenavigator.navigation.types.AnnotationName
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.PackageName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RingGraphBuilderTest {

    private fun dep(source: String, target: String) = PackageDependency(
        PackageName(ClassName(source).packageName().value),
        PackageName(ClassName(target).packageName().value),
        ClassName(source),
        ClassName(target),
    )

    @Test
    fun `a class referencing a framework package is an I O class`() {
        val impl = ClassName("com.app.infra.PollsRepositoryImpl")
        val poll = ClassName("com.app.domain.Poll")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(impl, poll),
            projectDeps = emptyList(),
            externalDeps = listOf(dep(impl.value, "org.jetbrains.exposed.sql.Table")),
            classKinds = emptyMap(),
            supertypes = emptyList(),
        )

        assertEquals(setOf(impl), graph.ioClasses)
        assertEquals(mapOf(impl to AdapterReason.FRAMEWORK_TYPE), graph.adapterReasons)
        assertEquals(mapOf(impl to ClassName("org.jetbrains.exposed.sql.Table")), graph.adapterEvidence)
    }

    @Test
    fun `a mid-graph class referencing a non-framework external library is not an I O class`() {
        val helper = ClassName("com.app.domain.Calendar")
        val caller = ClassName("com.app.polls.PollPage")
        val callee = ClassName("com.app.domain.Day")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(helper, caller, callee),
            projectDeps = listOf(dep(caller.value, helper.value), dep(helper.value, callee.value)),
            externalDeps = listOf(dep(helper.value, "kotlinx.html.DIV")),
            classKinds = emptyMap(),
            supertypes = emptyList(),
        )

        assertEquals(emptySet(), graph.ioClasses)
    }

    @Test
    fun `an interface is mapped to its project implementors`() {
        val port = ClassName("com.app.polls.PollsRepository")
        val impl = ClassName("com.app.infra.PollsRepositoryImpl")
        val fake = ClassName("com.app.polls.PollsRepositoryFake")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(port, impl, fake),
            projectDeps = emptyList(),
            externalDeps = emptyList(),
            classKinds = mapOf(port to ClassKind.INTERFACE, impl to ClassKind.CONCRETE, fake to ClassKind.CONCRETE),
            supertypes = listOf(
                StructuralSupertypeInfo(impl, port),
                StructuralSupertypeInfo(fake, port),
            ),
        )

        assertEquals(setOf(port), graph.interfaces)
        assertEquals(mapOf(port to setOf(impl, fake)), graph.implementedBy)
    }
    @Test
    fun `dependsOn is built from project dependencies`() {
        val service = ClassName("com.app.polls.PollService")
        val port = ClassName("com.app.polls.PollsRepository")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(service, port),
            projectDeps = listOf(dep(service.value, port.value)),
            externalDeps = emptyList(),
            classKinds = emptyMap(),
            supertypes = emptyList(),
        )

        assertEquals(mapOf(service to setOf(port)), graph.dependsOn)
    }

    @Test
    fun `composition roots combine configured entries with detected ones`() {
        val detectedRoot = ClassName("com.app.ApplicationKt")
        val configuredRoot = ClassName("com.app.TestWiring")
        val impl = ClassName("com.app.infra.PollsRepositoryImpl")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(detectedRoot, configuredRoot, impl),
            projectDeps = listOf(dep(detectedRoot.value, impl.value)),
            externalDeps = listOf(dep(impl.value, "java.sql.Connection")),
            classKinds = emptyMap(),
            supertypes = emptyList(),
            configuredCompositionRoots = setOf(configuredRoot),
        )

        assertEquals(setOf(detectedRoot, configuredRoot), graph.compositionRoots)
    }

    @Test
    fun `extraValuePackages suppresses a sink classification for a configured package prefix`() {
        val service = ClassName("com.app.polls.PollService")
        val idGen = ClassName("com.app.domain.PollId")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(service, idGen),
            projectDeps = listOf(dep(service.value, idGen.value)),
            externalDeps = listOf(dep(idGen.value, "io.viascom.nanoid.NanoId")),
            classKinds = emptyMap(),
            supertypes = emptyList(),
            extraValuePackages = setOf("io.viascom.nanoid."),
        )

        assertEquals(emptySet(), graph.ioClasses)
    }

    @Test
    fun `extraFrameworkPackages classifies a configured package prefix as a framework adapter`() {
        val service = ClassName("com.app.polls.PollService")
        val client = ClassName("com.app.infra.InternalQueueClient")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(service, client),
            projectDeps = listOf(dep(service.value, client.value)),
            externalDeps = listOf(dep(client.value, "com.acme.internalqueue.QueueClient")),
            classKinds = emptyMap(),
            supertypes = emptyList(),
            extraFrameworkPackages = setOf("com.acme.internalqueue."),
        )

        assertEquals(setOf(client), graph.ioClasses)
        assertEquals(AdapterReason.FRAMEWORK_TYPE, graph.adapterReasons[client])
        assertEquals(ClassName("com.acme.internalqueue.QueueClient"), graph.adapterEvidence[client])
    }

    @Test
    fun `a Spring Data repository interface with no compiled implementor becomes a port with a synthetic proxy adapter`() {
        val repository = ClassName("com.app.OwnerRepository")
        val service = ClassName("com.app.OwnerService")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(repository, service),
            projectDeps = listOf(dep(service.value, repository.value)),
            externalDeps = emptyList(),
            classKinds = mapOf(repository to ClassKind.INTERFACE),
            supertypes = emptyList(),
            signatureTypes = mapOf(repository to setOf(ClassName("org.springframework.data.jpa.repository.JpaRepository"))),
        )

        val proxy = ClassName("com.app.OwnerRepository\$GeneratedProxy")
        assertEquals(setOf(proxy), graph.ioClasses, "the interface itself is a port, not the adapter")
        assertEquals(AdapterReason.FRAMEWORK_GENERATED_PROXY, graph.adapterReasons[proxy])
        assertEquals(setOf(proxy), graph.implementedBy[repository])
        assertTrue(proxy in graph.classes)
    }

    @Test
    fun `a MicroProfile Rest Client interface is a port with a synthetic proxy, not a framework entry point adapter, despite sharing the Path annotation with server resources`() {
        // A real, reproducible conflict: @Path marks a JAX-RS server resource as a driving adapter
        // (AdapterReason.FRAMEWORK_ENTRY_POINT_ANNOTATION) -- but a MicroProfile Rest Client interface
        // is frequently ALSO @Path-annotated, describing an outbound HTTP call rather than an inbound
        // one. Without ProxyPortDetector recognizing @RegisterRestClient first, the interface itself
        // would be misclassified as the adapter (matching the entry-point annotation), instead of a
        // real port with a synthetic proxy implementor standing in for the framework-generated client.
        val client = ClassName("com.app.HeroRestClient")
        val consumer = ClassName("com.app.HeroClient")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(client, consumer),
            projectDeps = listOf(dep(consumer.value, client.value)),
            externalDeps = emptyList(),
            classKinds = mapOf(client to ClassKind.INTERFACE),
            supertypes = emptyList(),
            classAnnotations = mapOf(
                client to setOf(
                    AnnotationName("jakarta.ws.rs.Path"),
                    AnnotationName("org.eclipse.microprofile.rest.client.inject.RegisterRestClient"),
                ),
            ),
        )

        val proxy = ClassName("com.app.HeroRestClient\$GeneratedProxy")
        assertEquals(setOf(proxy), graph.ioClasses, "the client interface itself is a port, not the adapter")
        assertEquals(AdapterReason.FRAMEWORK_GENERATED_PROXY, graph.adapterReasons[proxy])
        assertEquals(setOf(proxy), graph.implementedBy[client])
    }

    // --- PORT_IMPLEMENTATION: a port implementation is classified with the adapter it stands in for.
    // project-a (the project that prompted this) has exactly one port with two implementors, so it cannot
    // exercise the over-reach risk at all. These cover it directly.

    private val port = ClassName("com.app.notification.EmailClient")
    private val realAdapter = ClassName("com.app.notification.ResendEmailClient")
    private val inMemory = ClassName("com.app.notification.FakeEmailClient")
    private val service = ClassName("com.app.notification.NotificationService")

    private fun portGraph(
        implementors: List<ClassName> = listOf(realAdapter, inMemory),
        classKinds: Map<ClassName, ClassKind> = mapOf(port to ClassKind.INTERFACE),
        programmedTo: Boolean = true,
    ) = RingGraphBuilder.build(
        projectClasses = setOf(port, service) + implementors,
        projectDeps = buildList {
            if (programmedTo) add(dep(service.value, port.value))
            implementors.forEach { add(dep(it.value, port.value)) }
        },
        externalDeps = listOf(dep(realAdapter.value, "io.ktor.client.HttpClient")),
        classKinds = classKinds,
        supertypes = implementors.map { StructuralSupertypeInfo(it, port) },
    )

    @Test
    fun `an implementation with no I O of its own is classified with the adapter implementing the same port`() {
        val graph = portGraph()

        assertEquals(AdapterReason.PORT_IMPLEMENTATION, graph.adapterReasons[inMemory])
        assertEquals(port, graph.adapterEvidence[inMemory], "evidence should name the port")
        assertTrue(inMemory in graph.ioClasses)
    }

    @Test
    fun `the adapter that carries the real evidence keeps its own reason`() {
        val graph = portGraph()

        assertEquals(AdapterReason.FRAMEWORK_TYPE, graph.adapterReasons[realAdapter])
    }

    // Over-reach guard 1: a domain interface is programmed to by every service, so the
    // "someone depends on the interface" condition does not protect it. Value types are excluded
    // outright — a data class is never an adapter, whatever it implements.
    @Test
    fun `a data class implementing the same interface as an adapter stays put`() {
        val dayPoll = ClassName("com.app.model.DayPoll")
        val timePoll = ClassName("com.app.model.TimePoll")
        val pollPort = ClassName("com.app.model.Poll")
        val user = ClassName("com.app.polls.PollService")

        val graph = RingGraphBuilder.build(
            projectClasses = setOf(pollPort, dayPoll, timePoll, user),
            projectDeps = listOf(dep(user.value, pollPort.value), dep(dayPoll.value, pollPort.value), dep(timePoll.value, pollPort.value)),
            externalDeps = listOf(dep(dayPoll.value, "io.ktor.client.HttpClient")),
            classKinds = mapOf(
                pollPort to ClassKind.INTERFACE,
                dayPoll to ClassKind.DATA_CLASS,
                timePoll to ClassKind.DATA_CLASS,
            ),
            supertypes = listOf(StructuralSupertypeInfo(dayPoll, pollPort), StructuralSupertypeInfo(timePoll, pollPort)),
        )

        assertEquals(null, graph.adapterReasons[timePoll], "a data class was dragged out by a sibling's framework reference")
    }

    // Over-reach guard 2: nothing programs to the interface, so it is a marker/utility interface
    // rather than a port — its implementors do not share a boundary.
    @Test
    fun `an interface nobody depends on does not propagate adapter classification`() {
        val graph = portGraph(programmedTo = false)

        assertEquals(null, graph.adapterReasons[inMemory])
    }

    @Test
    fun `an implementation that has its own adapter evidence keeps that reason rather than the port one`() {
        val secondAdapter = ClassName("com.app.notification.SmtpEmailClient")
        val graph = RingGraphBuilder.build(
            projectClasses = setOf(port, service, realAdapter, secondAdapter),
            projectDeps = listOf(dep(service.value, port.value), dep(realAdapter.value, port.value), dep(secondAdapter.value, port.value)),
            externalDeps = listOf(
                dep(realAdapter.value, "io.ktor.client.HttpClient"),
                dep(secondAdapter.value, "org.jetbrains.exposed.sql.Table"),
            ),
            classKinds = mapOf(port to ClassKind.INTERFACE),
            supertypes = listOf(StructuralSupertypeInfo(realAdapter, port), StructuralSupertypeInfo(secondAdapter, port)),
        )

        assertEquals(AdapterReason.FRAMEWORK_TYPE, graph.adapterReasons[secondAdapter])
    }
}
