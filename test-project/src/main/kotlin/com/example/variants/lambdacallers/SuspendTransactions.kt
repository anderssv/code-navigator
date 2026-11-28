package com.example.variants.lambdacallers

class Transaction

interface SuspendTransactionRunner {
    suspend fun <T> withNewTransaction(block: suspend (Transaction) -> T): T
}

class AccountService(private val transactionRunner: SuspendTransactionRunner) {
    suspend fun createOrUpdate(): Int {
        val result = transactionRunner.withNewTransaction { tx -> createAccount(tx) }
        return result + 1
    }

    suspend fun createAccount(tx: Transaction): Int = tx.hashCode()
}

// As in the report: the transaction lambda calls a PRIVATE function, which Kotlin reaches through access$createUser.
class RegistryUserService(private val transactionRunner: SuspendTransactionRunner) {
    suspend fun createOrUpdate(): Int {
        val result = transactionRunner.withNewTransaction { tx -> createUser(tx) }
        return result + 1
    }

    private suspend fun createUser(tx: Transaction): Int = tx.hashCode()
}
