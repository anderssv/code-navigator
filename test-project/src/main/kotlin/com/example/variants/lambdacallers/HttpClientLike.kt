package com.example.variants.lambdacallers

// As in bass-self-service: the path literal is written inside a suspend lambda, passed to a private inline helper.
class RegistryClient {
    suspend fun submitIdProof(): String = call { post("/api/v1/id-proof/submit") }

    fun plainLambda(): String = listOf(1).joinToString { "/api/v1/in-a-lambda" }

    private suspend fun <T> call(block: suspend () -> T): T = block()

    @Suppress("NOTHING_TO_INLINE")
    private inline fun post(path: String): String = path.uppercase()
}
