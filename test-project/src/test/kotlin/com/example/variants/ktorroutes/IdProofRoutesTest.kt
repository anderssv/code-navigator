package com.example.variants.ktorroutes

import io.ktor.client.request.post
import io.ktor.server.testing.testApplication

class IdProofRoutesTest {
    fun submits() = testApplication {
        application { module() }
        client.post("/api/v1/id-proof/submit")
    }
}
