package com.example.variants.inherited

// A method declared on a base class, called through a subclass: bytecode names the subclass as the owner.
abstract class BaseTask {
    fun buildOptions(): Map<String, String> = mapOf("a" to "b")
}

class ConcreteTask : BaseTask() {
    fun run(): Int = buildOptions().size
}

class TaskRunner {
    fun start(): Int = ConcreteTask().buildOptions().size
}
