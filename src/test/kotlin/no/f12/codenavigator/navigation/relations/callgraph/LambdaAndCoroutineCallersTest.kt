package no.f12.codenavigator.navigation.relations.callgraph

import no.f12.codenavigator.navigation.impact.ChangeImpactAnalyzer
import no.f12.codenavigator.navigation.types.ClassName
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Calls inside transaction lambdas and suspend functions, compiled by the real Kotlin compiler (fixtures: variants/lambdacallers). */
class LambdaAndCoroutineCallersTest {

    private val graph = CallGraphBuilder.build(listOf(File("test-project/build/classes/kotlin/main"))).data
    private val pkg = "com.example.variants.lambdacallers"
    private fun ref(cls: String, m: String) = MethodRef(ClassName("$pkg.$cls"), m)

    private fun impactOf(cls: String, m: String) =
        ChangeImpactAnalyzer.analyze(graph, setOf(ref(cls, m)), maxDepth = 5, filter = { !it.isGenerated(treatLambdaBodyAsGenerated = false, treatInitializersAsGenerated = false) })

    @Test
    fun `a call inside a transaction lambda reaches the method that writes the lambda`() {
        assertTrue(impactOf("UserService", "createUser").impacted.any { it.method == ref("UserFacade", "createOrUpdate") })
        assertTrue(impactOf("UserService", "updateUser").impacted.any { it.method == ref("UserFacade", "update") })
        assertTrue(impactOf("UserService", "store").impacted.any { it.method == ref("UserFacade", "save") })
    }

    @Test
    fun `a suspend function's state machine is neither a caller nor an entry point`() {
        assertEquals(setOf(ref("SubmitRoute", "handle")), graph.callersOf(ClassName("$pkg.SubmitService"), "submit"))

        val entryPoints = impactOf("UserService", "store").entryPoints.map { it.method.methodName }
        assertTrue("invokeSuspend" !in entryPoints, "$entryPoints")
    }

    @Test
    fun `calls inside lambdas compiled as classes, capturing or not, reach the method that writes them`() {
        assertTrue(impactOf("UserService", "createUser").impacted.any { it.method == ref("LegacyFacade", "capturing") })
        assertTrue(impactOf("Pinger", "ping").impacted.any { it.method == ref("LegacyFacade", "nonCapturing") }, "${impactOf("Pinger", "ping").impacted}")
    }

    @Test
    fun `a suspend lambda passed to an interface's suspend function, assigned to a variable, is the function that writes it`() {
        val impact = impactOf("AccountService", "createAccount")

        assertEquals(listOf(ref("AccountService", "createOrUpdate") to 1), impact.impacted.map { it.method to it.distance })
    }

    @Test
    fun `a private function called from a transaction lambda through its synthetic accessor has the lambda's function as caller`() {
        val tree = CallTreeBuilder.build(
            graph, listOf(ref("RegistryUserService", "createUser")), maxDepth = 3, direction = CallDirection.CALLERS,
            filter = CallGraphConfig("x", 3, projectOnly = true, filterSynthetic = true, scope = no.f12.codenavigator.navigation.types.Scope.ALL, format = no.f12.codenavigator.config.OutputFormat.TEXT).buildFilter(graph),
        ).single()

        assertTrue(tree.children.isNotEmpty(), "find-callers must not say (no callers)")
        assertEquals(listOf(ref("RegistryUserService", "createOrUpdate") to 1), impactOf("RegistryUserService", "createUser").impacted.map { it.method to it.distance })
    }

    @Test
    fun `a function called without its default arguments has the real caller, not the default bridge`() {
        val facade = ClassName("com.example.variants.defaultargs.NormalizationKt")

        assertTrue(MethodRef(facade, "normalize") in graph.callersOf(facade, "signature"), "${graph.callersOf(facade, "signature")}")
    }

    @Test
    fun `a suspend lambda calling the function it is written in is recursion, not a state machine`() {
        val poll = ref("Poller", "poll")
        val lambdaBody = MethodRef(ClassName("$pkg.Poller\$poll\$2"), "invokeSuspend")

        assertTrue(lambdaBody in graph.callersOf(poll.className, "poll"), "the lambda's recursive call is lost: ${graph.callersOf(poll.className, "poll")}")
        assertTrue(lambdaBody in graph.calleesOf(poll.className, "poll"), "the lambda body isn't linked to the function writing it")
        assertEquals(poll, graph.sourceMethodOf(lambdaBody))
    }

    @Test
    fun `an inline function called from its own class has that caller`() {
        val facade = ClassName("com.example.variants.inlinecallers.InlineAccessKt")

        assertTrue(MethodRef(facade, "usesOwnInline") in graph.callersOf(facade, "withPoll"), "${graph.callersOf(facade, "withPoll")}")
    }
}
