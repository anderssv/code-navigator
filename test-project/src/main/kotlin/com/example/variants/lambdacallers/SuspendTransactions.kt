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
