package com.example.variants.lambdacallers

object Pinger {
    fun ping(): Int = 4
}

// @JvmSerializableLambda makes the compiler emit a class per lambda, as Kotlin 1.x and -Xlambdas=class do.
class LegacyFacade(private val runner: TransactionRunner, private val users: UserService) {
    fun capturing(): Int = runner.withNewTransaction(@JvmSerializableLambda { users.createUser() })
    fun nonCapturing(): Int = runner.withNewTransaction(@JvmSerializableLambda { Pinger.ping() })
}
