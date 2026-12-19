package no.f12.codenavigator.navigation.ktor

import no.f12.codenavigator.navigation.relations.callgraph.CallGraphBuilder
import no.f12.codenavigator.navigation.relations.callgraph.MethodRef
import no.f12.codenavigator.navigation.types.ClassName
import no.f12.codenavigator.navigation.types.SourceSet
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Routes rebuilt from compiled Ktor code (fixtures: variants/ktorroutes, a real Ktor app and testApplication test). */
class KtorRoutesTest {

    private val dirs = listOf(
        File("test-project/build/classes/kotlin/main") to SourceSet.MAIN,
        File("test-project/build/classes/kotlin/test") to SourceSet.TEST,
    )
    private val graph = CallGraphBuilder.buildTagged(dirs).data
    private val routes = KtorRoutes.scan(dirs.map { it.first }, graph)
    private val pkg = "com.example.variants.ktorroutes"
    private val submitHandler = MethodRef(ClassName("$pkg.OrderRoutesKt\$registerOrderRoutes\$1\$1\$1"), "invokeSuspend")

    @Test
    fun `a handler body is the endpoint with its full path, verb and the guards around it`() {
        val endpoint = routes.endpointsOf(submitHandler).single()

        assertEquals("POST", endpoint.verb)
        assertEquals("/api/v1/orders/submit", endpoint.path)
        assertEquals(listOf("withOrderSubmitRole", "authenticate(orders)"), endpoint.guards)
    }

    @Test
    fun `a route without guards has none`() {
        val status = routes.all().single { it.verb == "GET" }

        assertEquals("/api/v1/orders/status/{id}", status.path)
        assertEquals(emptyList(), status.guards)
    }

    @Test
    fun `tests that call an endpoint over HTTP are found from the path they use`() {
        val endpoint = routes.endpointsOf(submitHandler).single()

        assertEquals(setOf(ClassName("$pkg.OrderRoutesTest")), routes.testsCalling(endpoint))
    }

    @Test
    fun `a method that is not in a route has no endpoint`() {
        assertTrue(routes.endpointsOf(MethodRef(ClassName("$pkg.OrderService"), "submit")).isEmpty())
    }

    @Test
    fun `routes a test harness installs again are not extra endpoints`() {
        val all = routes.all().filter { it.path.startsWith("/api/v1/orders") }

        assertEquals(listOf("GET /api/v1/orders/status/{id}", "POST /api/v1/orders/submit, inside withOrderSubmitRole → authenticate(orders)"), all.map { it.toString() }.sorted())
        assertEquals(1, routes.endpointsOf(submitHandler).size)
    }
}
