package com.example.variants.ktorroutes

import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

class OrderService {
    suspend fun submit(id: String): String = id
}

fun Route.withOrderSubmitRole(build: Route.() -> Unit) = authenticate("orders") { build() }

fun Route.registerOrderRoutes(service: OrderService) {
    route("/api/v1/orders") {
        withOrderSubmitRole {
            post("/submit") { call.respondText(service.submit("x")) }
        }
        get("/status/{id}") { call.respondText("ok") }
    }
}

fun Application.module() {
    routing { registerOrderRoutes(OrderService()) }
}
