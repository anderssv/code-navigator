package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.relations.callgraph.CallGraph
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.AnnotationName
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChangeImpactAnalyzerTest {

    private fun m(cls: String, name: String) = MethodRef(ClassName("a.$cls"), name)

    private val target = m("Person", "actionsOn")
    private val section = m("web.Page", "section")
    private val route = m("web.Routes", "get")
    private val job = m("jobs.Nightly", "run")
    private val test = m("PersonTest", "works")
    private val viaPort = m("Service", "handle")
    private val port = m("PersonPort", "actionsOn")

    private val graph = CallGraph(
        mapOf(
            section to setOf(target),
            route to setOf(section),
            job to setOf(target),
            test to setOf(target),
            viaPort to setOf(port),
        ),
        sourceSets = mapOf(ClassName("a.PersonTest") to SourceSet.TEST),
        sourceFiles = mapOf(ClassName("a.web.Page") to "Page.kt"),
    )

    private fun analyze(maxDepth: Int = 5, annotations: Map<MethodRef, Set<AnnotationName>> = emptyMap()) = ChangeImpactAnalyzer.analyze(
        graph, seeds = setOf(target), maxDepth = maxDepth,
        classToInterfaces = mapOf(ClassName("a.Person") to setOf(ClassName("a.PersonPort"))),
        methodAnnotations = annotations,
    )

    @Test
    fun `every caller up the chain is impacted, with its distance from the change`() {
        val impact = analyze()

        assertEquals(mapOf(section to 1, route to 2, job to 1, test to 1, viaPort to 1), impact.impacted.associate { it.method to it.distance })
    }

    @Test
    fun `callers through an interface the class implements are impacted too`() {
        assertTrue(analyze().impacted.any { it.method == viaPort })
    }

    @Test
    fun `prod methods nothing calls are the entry points the change reaches, tests are listed apart`() {
        val impact = analyze()

        assertEquals(setOf(route, job, viaPort), impact.entryPoints.map { it.method }.toSet())
        assertEquals(setOf(ClassName("a.PersonTest")), impact.testClasses)
    }

    @Test
    fun `a framework-annotated method is an entry point even when something calls it`() {
        val impact = analyze(annotations = mapOf(section to setOf(AnnotationName("org.springframework.web.bind.annotation.GetMapping"))))

        assertTrue(impact.entryPoints.any { it.method == section })
    }

    @Test
    fun `the depth limit is reported, and a cut method is not taken for an entry point`() {
        val impact = analyze(maxDepth = 1)

        assertFalse(impact.impacted.any { it.method == route })
        assertEquals(1, impact.cutAtDepth)
        assertFalse(impact.entryPoints.any { it.method == section })
    }

    @Test
    fun `methods of the changed class itself are not reported as impacted`() {
        val inner = m("Person", "helper")
        val g = CallGraph(mapOf(inner to setOf(target), section to setOf(inner)))

        val impact = ChangeImpactAnalyzer.analyze(g, seeds = setOf(target, inner), maxDepth = 5, changedClasses = setOf(ClassName("a.Person")))

        assertEquals(listOf(section), impact.impacted.map { it.method })
    }

    @Test
    fun `when one method changes, other methods of its class that call it are impacted`() {
        val inner = m("Person", "helper")
        val g = CallGraph(mapOf(inner to setOf(target)))

        val impact = ChangeImpactAnalyzer.analyze(g, seeds = setOf(target), maxDepth = 5)

        assertEquals(listOf(inner), impact.impacted.map { it.method })
    }

    @Test
    fun `a class that only holds the type is listed once, and its constructor and accessors are not entry points`() {
        val g = CallGraph(emptyMap())
        val holder = listOf(m("Holder", "<field>"), m("Holder", "<init>"), m("Holder", "getPerson"))

        val impact = ChangeImpactAnalyzer.analyze(g, seeds = setOf(target), maxDepth = 5, directUsers = holder.toSet())

        assertEquals(listOf(m("Holder", "<init>"), m("Holder", "getPerson")), impact.impacted.map { it.method })
        assertTrue(impact.entryPoints.isEmpty(), "${impact.entryPoints}")
    }

    @Test
    fun `each entry point says why it is one`() {
        val main = m("AppKt", "main")
        val g = CallGraph(mapOf(main to setOf(route), route to setOf(section), section to setOf(target), job to setOf(target)))

        val impact = ChangeImpactAnalyzer.analyze(
            g, seeds = setOf(target), maxDepth = 5,
            methodAnnotations = mapOf(route to setOf(AnnotationName("org.springframework.web.bind.annotation.GetMapping"))),
        )

        assertEquals(
            mapOf(route to "spring @GetMapping", main to "main", job to "nothing in the project calls it"),
            impact.entryPoints.associate { it.method to it.entryReason },
        )
    }

    @Test
    fun `an annotation that only means a framework touches the method does not make it an entry point`() {
        val impact = analyze(annotations = mapOf(section to setOf(AnnotationName("com.fasterxml.jackson.annotation.JsonProperty"))))

        assertFalse(impact.entryPoints.any { it.method == section })
    }

    @Test
    fun `compiler-made bodies collapse into one line for the source method they are written in`() {
        val inner = MethodRef(ClassName("a.Routes\$register\$1\$1"), "invokeSuspend")
        val outerLambda = MethodRef(ClassName("a.Routes\$register\$1"), "invoke")
        val register = m("Routes", "register")
        val module = m("AppKt", "module")
        val g = CallGraph(
            mapOf(inner to setOf(target), module to setOf(register)),
            lineNumbers = mapOf(inner to 33, register to 20),
            declaredMethods = mapOf(
                ClassName("a.Routes") to setOf("register"),
                ClassName("a.Routes\$register\$1") to setOf("<init>", "invoke"),
                ClassName("a.Routes\$register\$1\$1") to setOf("<init>", "invokeSuspend", "invoke", "create"),
                ClassName("a.AppKt") to setOf("module"),
            ),
        )

        val impact = ChangeImpactAnalyzer.analyze(g, seeds = setOf(target), maxDepth = 5)

        assertEquals(listOf(module to 2, register to 1), impact.impacted.map { it.method to it.distance })
        assertEquals(33, impact.impacted.single { it.method == register }.lineNumber, "the line of the call, inside the lambda")
        assertEquals(listOf(module), impact.entryPoints.map { it.method })
    }

    @Test
    fun `a static initializer is never an entry point`() {
        val clinit = m("Algorithm", "<clinit>")
        val g = CallGraph(mapOf(clinit to setOf(target)))

        val impact = ChangeImpactAnalyzer.analyze(g, seeds = setOf(target), maxDepth = 5)

        assertTrue(impact.entryPoints.isEmpty(), "${impact.entryPoints}")
    }

    @Test
    fun `changed property accessors fold into one line per class`() {
        val changed = setOf(m("Proof", "getGaiaId"), m("Proof", "getArchiveId"), m("Proof", "isActive"), m("Proof", "component1"), m("Proof", "copy"), m("Svc", "run"))
        val impact = ChangeImpactAnalyzer.analyze(CallGraph(emptyMap()), seeds = changed, maxDepth = 5)

        val text = no.f12.codenavigator.navigation.impact.ChangeImpactFormatter.format(impact, no.f12.codenavigator.config.OutputFormat.LLM)

        assertTrue(text.contains("Changed:\n  a.Proof: properties archiveId, gaiaId, isActive\n  a.Svc.run\n"), text)
        assertTrue(text.lines().first().startsWith("Change impact of 1 method and 3 properties in 2 classes:"), text.lines().first())
    }

    @Test
    fun `property names that start with capitals keep them`() {
        val changed = setOf(m("ConstantsKt", "getBUSINESS_ZONE"), m("ConstantsKt", "getSUPPORTED_LANGUAGES"), m("ConstantsKt", "getURL"), m("ConstantsKt", "getGaiaId"), m("Svc", "run"))
        val impact = ChangeImpactAnalyzer.analyze(CallGraph(emptyMap()), seeds = changed, maxDepth = 5)

        val text = no.f12.codenavigator.navigation.impact.ChangeImpactFormatter.format(impact, no.f12.codenavigator.config.OutputFormat.LLM)

        assertTrue(text.contains("a.ConstantsKt: properties BUSINESS_ZONE, SUPPORTED_LANGUAGES, URL, gaiaId"), text)
    }
}
