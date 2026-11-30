package com.example.variants.ktorroutes

import io.ktor.client.request.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication

// An E2E harness that installs the app's routes itself (like a withTestContext helper): not a second set of endpoints.
class OrderHarness {
    private fun ApplicationTestBuilder.setup() {
        application { routing { registerOrderRoutes(OrderService()) } }
    }

    fun app(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication { setup(); block() }
}

fun withOrderHarness(block: OrderHarness.() -> Unit) = OrderHarness().block()

class OrderHarnessUse {
    fun status() = withOrderHarness { app { client.get("/api/v1/orders/status/1") } }
}
