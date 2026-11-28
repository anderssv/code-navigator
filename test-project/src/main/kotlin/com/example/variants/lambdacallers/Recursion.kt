package com.example.variants.lambdacallers

// A suspend lambda that calls the function it is written in: recursion, not a coroutine state machine calling back.
class Poller(private val runner: TransactionRunner) {
    suspend fun poll(n: Int): Int = runner.suspending { if (n > 0) poll(n - 1) else 0 }
}
