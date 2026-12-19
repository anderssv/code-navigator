// Fixture for cnavDecisions: two endpoints in one function, each with branches of its own.
package com.example.variants.decisions

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route

class DecisionService {
    suspend fun submit(id: String): String = id
}

fun Route.registerDecisionRoutes(service: DecisionService) {
    route("/decisions/{id}") {
        post("/submit") {
            val amount = call.parameters["amount"]!!.toInt()
            if (amount > 100_000) return@post call.respondText("review")
            call.respondText(service.submit("x"))
        }
        post("/cancel") {
            val reason = call.parameters["reason"]
            if (reason == null) return@post call.respondText("missing")
            call.respondText(service.submit(reason))
        }
    }
}

fun Route.registerAll(service: DecisionService) = registerDecisionRoutes(service)
