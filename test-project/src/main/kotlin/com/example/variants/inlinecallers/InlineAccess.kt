package com.example.variants.inlinecallers

class PollContext(val id: String)

/** Inlined into every call site, so no call edge survives for bytecode analysis to find. */
inline fun withPoll(id: String, block: (PollContext) -> String): String = block(PollContext(id))

fun notInlined(id: String): String = id

class AdminRoutes {
    fun handleEdit(): String = withPoll("edit") { it.id }
    fun handleDelete(): String = withPoll("delete") { it.id }
    fun handleList(): String = notInlined("list")
}

/** Called from nowhere: an inline function whose callers can't be found from bytecode alone. */
inline fun unusedInline(id: String): String = id.uppercase()

/** Calls an inline function from the same file, so the inlined body's class is the caller's own. */
fun usesOwnInline(): String = withPoll("own") { it.id }
