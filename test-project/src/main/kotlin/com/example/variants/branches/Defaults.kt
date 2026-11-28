package com.example.variants.branches

// A call leaving out a default argument (through plan$default) and a call on an object (through INSTANCE).
object Clock { fun now(): Long = 1 }

class Scheduler(private val repo: Repo) {
    fun plan(hard: Boolean = false): Long {
        if (hard) repo.delete(1)
        return Clock.now()
    }

    fun run(): Long = plan()
}
