package com.example.variants.lambdacallers

class Tx

class TransactionRunner {
    fun <T> withNewTransaction(block: () -> T): T = block()
    fun <T> inTx(block: Tx.() -> T): T = Tx().block()
    suspend fun <T> suspending(block: suspend () -> T): T = block()
}

class UserService {
    fun createUser(): Int = 1
    fun updateUser(): Int = 2
    suspend fun store(): Int = 3
}
