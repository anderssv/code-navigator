package no.f12.codenavigator.navigation.impact

import no.f12.codenavigator.navigation.ktor.Endpoint
import kotlin.test.Test
import kotlin.test.assertEquals

/** Many endpoints reached from shared code are listed by path prefix and wrapper, so a long list can be scanned. */
class EndpointGroupingTest {

    private val auth = listOf("authenticate(app-token)")

    @Test
    fun `endpoints are grouped by their first path segments and their wrappers`() {
        val endpoints = listOf(
            Endpoint("POST", "/api/orders/v1/{id}", auth), Endpoint("POST", "/api/orders/v1/{id}/approve", auth),
            Endpoint("GET", "/api/orders/v1/{id}/{lang}", emptyList()),
            Endpoint("POST", "/api/consent/v1/check", auth), Endpoint("POST", "/api/consent/v1/grant", auth),
            Endpoint("POST", "/api/consent/v1/withdraw", auth),
        )

        assertEquals(
            """
            /api/consent/v1, inside authenticate(app-token) (3):
              POST /check
              POST /grant
              POST /withdraw
            /api/orders/v1 (1):
              GET /{id}/{lang}
            /api/orders/v1, inside authenticate(app-token) (2):
              POST /{id}
              POST /{id}/approve
            """.trimIndent(),
            EndpointGrouping.render(endpoints, indent = ""),
        )
    }

    @Test
    fun `a few endpoints stay one per line`() {
        val endpoints = listOf(Endpoint("GET", "/a/b/c", emptyList()), Endpoint("POST", "/a/b/d", auth))

        assertEquals("GET /a/b/c\nPOST /a/b/d, inside authenticate(app-token)", EndpointGrouping.render(endpoints, indent = ""))
    }
}
