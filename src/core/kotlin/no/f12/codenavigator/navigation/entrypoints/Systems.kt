package no.f12.codenavigator.navigation.entrypoints

import no.f12.codenavigator.navigation.effects.EffectNode

/** What an effect changes, as far as a library call tells. */
object Systems {

    private val TRANSACTION = setOf("DB commit", "DB rollback")
    private val READ_PREFIXES = listOf("get", "list", "download", "head", "query", "scan", "find", "retrieve", "connect")
    private val MAY_READ = setOf("HTTP", "Remote call", "File transfer")
    private val CACHES = listOf("redis.", "io.lettuce.", "org.springframework.data.redis.")
    private const val REDIS = "Redis"
    private const val SQL = "SQL"

    /** Commits belong to the writes before them. A call that can't be told from a read by its name counts as a change. */
    fun isChange(effect: EffectNode.Effect): Boolean = when (effect.kind) {
        "DB read" -> false
        in TRANSACTION -> false
        in MAY_READ -> READ_PREFIXES.none { effect.call.methodName.startsWith(it) }
        else -> true
    }

    fun nameOf(effect: EffectNode.Effect): String {
        val owner = effect.call.className.value
        return when {
            CACHES.any(owner::startsWith) -> REDIS
            "mongo" in owner -> "MongoDB"
            effect.kind.startsWith("DB ") -> SQL
            else -> "${effect.kind} via ${effect.inMethod.className.value.substringAfterLast('.').substringBefore('$')}"
        }
    }
}
