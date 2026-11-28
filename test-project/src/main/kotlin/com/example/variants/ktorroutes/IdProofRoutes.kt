package com.example.variants.ktorroutes

import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

class IdProofService {
    suspend fun submit(id: String): String = id
}

fun Route.withRegistrySubmitRole(build: Route.() -> Unit) = authenticate("registry") { build() }

fun Route.registerIdProofRoutes(service: IdProofService) {
    route("/api/v1/id-proof") {
        withRegistrySubmitRole {
            post("/submit") { call.respondText(service.submit("x")) }
        }
        get("/status/{id}") { call.respondText("ok") }
    }
}

fun Application.module() {
    routing { registerIdProofRoutes(IdProofService()) }
}
