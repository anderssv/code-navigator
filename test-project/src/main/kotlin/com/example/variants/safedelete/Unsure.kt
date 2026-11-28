package com.example.variants.safedelete

// Cases where a bytecode usage scan of the exact class misses that a method is in use.
class SelfUser {
    fun helper(): Int = 1
    fun run(): Int = helper() + 1
}

interface Greeter {
    fun greet(): String
}

abstract class BaseGreeter : Greeter

class PoliteGreeter : BaseGreeter() {
    override fun greet(): String = "hi"
}

class GreeterUser(private val greeter: Greeter) {
    fun use(): String = greeter.greet()
}

class Overloaded {
    fun pick(a: Int): Int = a
    fun pick(a: String): String = a
}
